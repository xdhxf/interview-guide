package interview.guide.modules.interview.service;

import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.interview.model.InterviewAnswerEvaluationDTO;
import interview.guide.modules.interview.model.InterviewAnswerEvaluationDTO.NextStepHints;
import interview.guide.modules.knowledgebase.service.KnowledgeBaseVectorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 单题作答评估：四维度分数、漏洞与知识库增强话术，并输出供智能体路由的显式信号。
 */
@Service
public class PerAnswerEvaluationService {

    private static final Logger log = LoggerFactory.getLogger(PerAnswerEvaluationService.class);

    private final ChatClient chatClient;
    private final StructuredOutputInvoker structuredOutputInvoker;
    private final PromptTemplate systemPromptTemplate;
    private final PromptTemplate userPromptTemplate;
    private final BeanOutputConverter<PerAnswerEvalLlmDto> outputConverter;
    private final KnowledgeBaseVectorService vectorService;

    @Value("${app.interview.per-answer-eval.rag-top-k:6}")
    private int ragTopK;

    @Value("${app.interview.per-answer-eval.rag-min-score:0.22}")
    private double ragMinScore;

    @Value("${app.interview.per-answer-eval.kb-excerpt-max-chars:12000}")
    private int kbExcerptMaxChars;

    private record PerAnswerEvalLlmDto(
        int professionalismScore,
        int logicScore,
        int completenessScore,
        int rhetoricScore,
        int categoryKnowledgeScore,
        List<String> gaps,
        List<String> answerVulnerabilities,
        String optimizedAnswerScript,
        boolean needKnowledgeSupplement,
        boolean weakFoundation,
        boolean logicDisorganized,
        List<String> suggestedRagQueries,
        boolean suggestSimplerQuestion
    ) {}

    public PerAnswerEvaluationService(
        ChatClient.Builder chatClientBuilder,
        StructuredOutputInvoker structuredOutputInvoker,
        KnowledgeBaseVectorService vectorService,
        @Value("classpath:prompts/interview-per-answer-eval-system.st") Resource systemResource,
        @Value("classpath:prompts/interview-per-answer-eval-user.st") Resource userResource
    ) throws IOException {
        this.chatClient = chatClientBuilder.build();
        this.structuredOutputInvoker = structuredOutputInvoker;
        this.vectorService = vectorService;
        this.systemPromptTemplate = new PromptTemplate(systemResource.getContentAsString(StandardCharsets.UTF_8));
        this.userPromptTemplate = new PromptTemplate(userResource.getContentAsString(StandardCharsets.UTF_8));
        this.outputConverter = new BeanOutputConverter<>(PerAnswerEvalLlmDto.class);
    }

    /**
     * 评估单题作答；若传入 knowledgeBaseIds 则先检索片段再生成优化话术。
     */
    public InterviewAnswerEvaluationDTO evaluate(
        int questionIndex,
        String question,
        String userAnswer,
        String category,
        String questionType,
        String resumeSummary,
        List<Long> knowledgeBaseIds
    ) {
        if (question == null || question.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "题目内容不能为空");
        }
        if (userAnswer == null || userAnswer.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户回答不能为空");
        }

        String resume = resumeSummary == null ? "" : resumeSummary;
        if (resume.length() > 600) {
            resume = resume.substring(0, 600) + "...";
        }

        String kbExcerpts = buildKnowledgeExcerpts(question, category, userAnswer, knowledgeBaseIds);
        boolean kbUsed = !kbExcerpts.isBlank() && !"(未绑定知识库或未检索到相关片段)".equals(kbExcerpts);

        Map<String, Object> vars = new HashMap<>();
        vars.put("resumeSummary", resume.isBlank() ? "（无）" : resume);
        vars.put("category", category == null || category.isBlank() ? "（未标注）" : category);
        vars.put("questionType", questionType == null || questionType.isBlank() ? "UNKNOWN" : questionType);
        vars.put("question", question.trim());
        vars.put("userAnswer", userAnswer.trim());
        vars.put("kbExcerpts", kbExcerpts);

        String systemPrompt = systemPromptTemplate.render();
        String userPrompt = userPromptTemplate.render(vars);
        String systemWithFormat = systemPrompt + "\n\n" + outputConverter.getFormat();

        PerAnswerEvalLlmDto dto = structuredOutputInvoker.invoke(
            chatClient,
            systemWithFormat,
            userPrompt,
            outputConverter,
            ErrorCode.INTERVIEW_EVALUATION_FAILED,
            "单题评估失败：",
            "per-answer-eval",
            log
        );

        return mapToDto(questionIndex, category, questionType, kbUsed, dto);
    }

    private String buildKnowledgeExcerpts(
        String question,
        String category,
        String userAnswer,
        List<Long> knowledgeBaseIds
    ) {
        if (knowledgeBaseIds == null || knowledgeBaseIds.isEmpty()) {
            return "(未绑定知识库或未检索到相关片段)";
        }
        String query = String.join("\n", question, category == null ? "" : category, shorten(userAnswer, 400)).trim();
        List<Document> docs = vectorService.similaritySearch(query, knowledgeBaseIds, ragTopK, ragMinScore);
        if (docs == null || docs.isEmpty()) {
            return "(未绑定知识库或未检索到相关片段)";
        }
        String joined = docs.stream()
            .map(Document::getText)
            .filter(t -> t != null && !t.isBlank())
            .collect(Collectors.joining("\n\n---\n\n"));
        if (joined.length() > kbExcerptMaxChars) {
            return joined.substring(0, kbExcerptMaxChars) + "\n...(截断)";
        }
        return joined;
    }

    private static String shorten(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max) + "...";
    }

    private static InterviewAnswerEvaluationDTO mapToDto(
        int questionIndex,
        String category,
        String questionType,
        boolean kbUsed,
        PerAnswerEvalLlmDto dto
    ) {
        List<String> gaps = dto.gaps() == null ? List.of() : dto.gaps().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        List<String> vuln = dto.answerVulnerabilities() == null
            ? List.of()
            : dto.answerVulnerabilities().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
        List<String> ragQueries = dto.suggestedRagQueries() == null
            ? List.of()
            : dto.suggestedRagQueries().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();

        NextStepHints hints = new NextStepHints(
            dto.needKnowledgeSupplement(),
            dto.weakFoundation(),
            dto.logicDisorganized(),
            dto.suggestSimplerQuestion(),
            ragQueries
        );

        String script = dto.optimizedAnswerScript() == null ? "" : dto.optimizedAnswerScript().trim();

        return new InterviewAnswerEvaluationDTO(
            questionIndex,
            category == null ? "" : category,
            questionType == null ? "" : questionType,
            clampScore(dto.professionalismScore()),
            clampScore(dto.logicScore()),
            clampScore(dto.completenessScore()),
            clampScore(dto.rhetoricScore()),
            clampScore(dto.categoryKnowledgeScore()),
            gaps,
            vuln,
            script,
            kbUsed,
            hints
        );
    }

    private static int clampScore(int v) {
        return Math.max(0, Math.min(100, v));
    }
}
