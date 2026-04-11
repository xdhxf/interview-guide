package interview.guide.modules.agent.tools;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.knowledgebase.service.KnowledgeBaseVectorService;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * RAG 检索原子工具：仅返回向量检索片段文本，由智能体综合推理。
 */
@Component
public class RagRetrieveTool implements AgentAtomicTool {

    private final KnowledgeBaseVectorService vectorService;

    @Value("${app.agent.rag.tool-top-k:6}")
    private int toolTopK;

    @Value("${app.agent.rag.tool-min-score:0.25}")
    private double toolMinScore;

    public RagRetrieveTool(KnowledgeBaseVectorService vectorService) {
        this.vectorService = vectorService;
    }

    @Override
    public String name() {
        return "rag_retrieve";
    }

    @Override
    public String description() {
        return "从绑定知识库做向量检索，返回相关文本片段，仅用于增强问题上下文；最终答案须由模型结合外部检索等综合生成，不得把片段当作标准答案。";
    }

    @Override
    public String run(String actionInput, ReactAgentState state) {
        String query = actionInput == null ? "" : actionInput.trim();
        if (query.isEmpty()) {
            return "[Observation] 检索失败：action_input 为空。";
        }
        List<Long> kbIds = ReactAgentState.parseKbIds(
            state.value(ReactAgentState.KB_IDS_JSON).map(Object::toString).orElse("")
        );
        if (kbIds.isEmpty()) {
            return "[Observation] 未绑定知识库 ID，无法检索。请在调用智能体时传入 knowledgeBaseIds。";
        }
        List<Document> docs = vectorService.similaritySearch(query, kbIds, toolTopK, toolMinScore);
        if (docs == null || docs.isEmpty()) {
            return "[Observation] 未检索到与查询足够相关的片段。";
        }
        String joined = docs.stream()
            .map(Document::getText)
            .filter(t -> t != null && !t.isBlank())
            .collect(Collectors.joining("\n\n---\n\n"));
        return "[Observation] 检索到 " + docs.size() + " 条片段：\n" + joined;
    }
}
