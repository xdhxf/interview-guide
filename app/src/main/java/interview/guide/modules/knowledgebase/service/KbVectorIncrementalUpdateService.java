package interview.guide.modules.knowledgebase.service;

import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.knowledgebase.model.KbVectorIncrementalResultDTO;
import interview.guide.modules.knowledgebase.repository.KnowledgeBaseRepository;
import interview.guide.modules.knowledgebase.repository.VectorRepository;
import interview.guide.modules.knowledgebase.support.KnowledgeBaseKeywordUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TextSplitter;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 向量库增量更新：分块、向量相似度去重、关键词精确去重、局部重合时抽取增量再入库。
 */
@Service
public class KbVectorIncrementalUpdateService {

    private static final Logger log = LoggerFactory.getLogger(KbVectorIncrementalUpdateService.class);

    private final KnowledgeBaseVectorService vectorService;
    private final VectorRepository vectorRepository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;
    private final ChatClient chatClient;
    private final StructuredOutputInvoker structuredOutputInvoker;
    private final TextSplitter textSplitter;
    private final PromptTemplate deltaSystemTemplate;
    private final PromptTemplate deltaUserTemplate;
    private final BeanOutputConverter<DeltaExtractDto> deltaConverter;

    @Value("${app.agent.kb-incremental.duplicate-similarity-threshold:0.85}")
    private double duplicateSimilarityThreshold;

    @Value("${app.agent.kb-incremental.merge-candidate-min-similarity:0.5}")
    private double mergeCandidateMinSimilarity;

    @Value("${app.agent.kb-incremental.dedup-top-k:8}")
    private int dedupTopK;

    @Value("${app.agent.kb-incremental.min-delta-chars:15}")
    private int minDeltaChars;

    private record DeltaExtractDto(String deltaText, boolean worthInserting) {}

    public KbVectorIncrementalUpdateService(
        KnowledgeBaseVectorService vectorService,
        VectorRepository vectorRepository,
        KnowledgeBaseRepository knowledgeBaseRepository,
        ChatClient.Builder chatClientBuilder,
        StructuredOutputInvoker structuredOutputInvoker,
        @Value("classpath:prompts/kb-incremental-delta-system.st") Resource deltaSystemResource,
        @Value("classpath:prompts/kb-incremental-delta-user.st") Resource deltaUserResource
    ) throws IOException {
        this.vectorService = vectorService;
        this.vectorRepository = vectorRepository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.chatClient = chatClientBuilder.build();
        this.structuredOutputInvoker = structuredOutputInvoker;
        this.textSplitter = new TokenTextSplitter();
        this.deltaSystemTemplate = new PromptTemplate(deltaSystemResource.getContentAsString(StandardCharsets.UTF_8));
        this.deltaUserTemplate = new PromptTemplate(deltaUserResource.getContentAsString(StandardCharsets.UTF_8));
        this.deltaConverter = new BeanOutputConverter<>(DeltaExtractDto.class);
    }

    /**
     * @param agentAllowedKbIds 当前智能体会话绑定的知识库 ID，用于校验目标库是否允许写入
     */
    @Transactional
    public KbVectorIncrementalResultDTO upsert(Long knowledgeBaseId, String rawContent, List<Long> agentAllowedKbIds) {
        Objects.requireNonNull(knowledgeBaseId, "knowledgeBaseId");
        if (rawContent == null || rawContent.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "待入库内容不能为空");
        }
        if (agentAllowedKbIds == null || agentAllowedKbIds.stream().noneMatch(id -> id != null && id.equals(knowledgeBaseId))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "knowledgeBaseId 不在当前会话绑定的知识库列表中");
        }
        knowledgeBaseRepository.findById(knowledgeBaseId)
            .orElseThrow(() -> new BusinessException(ErrorCode.KNOWLEDGE_BASE_NOT_FOUND));

        List<String> notes = new ArrayList<>();
        int chunksTotal = 0;
        int inserted = 0;
        int skippedVectorDuplicate = 0;
        int skippedKeywordDuplicate = 0;
        int mergedPartialInserted = 0;
        int skippedNoNewInfo = 0;

        List<Document> initialChunks = textSplitter.apply(List.of(new Document(rawContent.trim())));
        chunksTotal = initialChunks.size();

        for (Document doc : initialChunks) {
            String chunkText = doc.getText();
            if (chunkText == null || chunkText.isBlank()) {
                continue;
            }
            String kwSig = KnowledgeBaseKeywordUtils.canonicalKeywordSignature(chunkText);
            if (!kwSig.isEmpty() && vectorRepository.existsKeywordSignature(knowledgeBaseId, kwSig)) {
                skippedKeywordDuplicate++;
                log.debug("跳过关键词重复: kbId={}, sig.len={}", knowledgeBaseId, kwSig.length());
                continue;
            }

            List<Document> highHits = vectorService.similaritySearch(
                chunkText,
                List.of(knowledgeBaseId),
                dedupTopK,
                duplicateSimilarityThreshold
            );
            if (!highHits.isEmpty()) {
                boolean sameText = highHits.stream()
                    .anyMatch(h -> normalize(chunkText).equals(normalize(h.getText())));
                if (sameText) {
                    skippedVectorDuplicate++;
                    continue;
                }
                skippedVectorDuplicate++;
                log.debug("跳过向量高相似重复: kbId={}, hits={}", knowledgeBaseId, highHits.size());
                continue;
            }

            List<Document> mergeHits = vectorService.similaritySearch(
                chunkText,
                List.of(knowledgeBaseId),
                1,
                mergeCandidateMinSimilarity
            );
            if (!mergeHits.isEmpty()) {
                String existing = mergeHits.get(0).getText();
                DeltaExtractDto delta = extractDelta(chunkText, existing);
                if (!delta.worthInserting() || delta.deltaText() == null || delta.deltaText().isBlank()) {
                    skippedNoNewInfo++;
                    continue;
                }
                String deltaBody = delta.deltaText().trim();
                if (deltaBody.length() < minDeltaChars) {
                    skippedNoNewInfo++;
                    continue;
                }
                int n = insertPreparedParts(knowledgeBaseId, deltaBody, notes, true);
                mergedPartialInserted += n;
                continue;
            }

            inserted += insertPreparedParts(knowledgeBaseId, chunkText, notes, false);
        }

        notes.add("duplicateSimilarityThreshold=" + duplicateSimilarityThreshold
            + ", mergeCandidateMinSimilarity=" + mergeCandidateMinSimilarity);

        return new KbVectorIncrementalResultDTO(
            knowledgeBaseId,
            chunksTotal,
            inserted,
            skippedVectorDuplicate,
            skippedKeywordDuplicate,
            mergedPartialInserted,
            skippedNoNewInfo,
            notes
        );
    }

    private int insertPreparedParts(Long knowledgeBaseId, String textBody, List<String> notes, boolean fromMerge) {
        List<Document> parts = textSplitter.apply(List.of(new Document(textBody)));
        List<Document> toAdd = new ArrayList<>();
        for (Document p : parts) {
            String t = p.getText();
            if (t == null || t.isBlank()) {
                continue;
            }
            String kw = KnowledgeBaseKeywordUtils.canonicalKeywordSignature(t);
            if (!kw.isEmpty() && vectorRepository.existsKeywordSignature(knowledgeBaseId, kw)) {
                continue;
            }
            List<Document> subHigh = vectorService.similaritySearch(
                t,
                List.of(knowledgeBaseId),
                dedupTopK,
                duplicateSimilarityThreshold
            );
            if (!subHigh.isEmpty()) {
                continue;
            }
            p.getMetadata().put("kw_sig", kw);
            p.getMetadata().put("source", "kb_incremental_agent");
            p.getMetadata().put("ingested_at", Instant.now().toString());
            if (fromMerge) {
                p.getMetadata().put("merge_partial", "true");
            }
            toAdd.add(p);
        }
        if (toAdd.isEmpty()) {
            return 0;
        }
        vectorService.addDocumentsIncremental(knowledgeBaseId, toAdd);
        if (fromMerge) {
            notes.add("partial_merge_writes=" + toAdd.size());
        }
        return toAdd.size();
    }

    private DeltaExtractDto extractDelta(String incoming, String existing) {
        String system = deltaSystemTemplate.render();
        Map<String, Object> vars = new HashMap<>();
        vars.put("existing", shorten(existing, 6000));
        vars.put("incoming", shorten(incoming, 6000));
        String user = deltaUserTemplate.render(vars);
        String systemWithFormat = system + "\n\n" + deltaConverter.getFormat();
        return structuredOutputInvoker.invoke(
            chatClient,
            systemWithFormat,
            user,
            deltaConverter,
            ErrorCode.AI_SERVICE_ERROR,
            "增量去重抽取失败：",
            "kb-incremental-delta",
            log
        );
    }

    private static String shorten(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "\n...(截断)";
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("\\s+", " ").trim();
    }
}
