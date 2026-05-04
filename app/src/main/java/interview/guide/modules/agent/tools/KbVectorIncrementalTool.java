package interview.guide.modules.agent.tools;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.knowledgebase.model.KbVectorIncrementalResultDTO;
import interview.guide.modules.knowledgebase.service.KbVectorIncrementalUpdateService;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 将实时检索到的招聘/面经等新知识分块、去重后增量写入 pgvector，反向增强绑定知识库的检索效果。
 */
@Component
public class KbVectorIncrementalTool implements AgentAtomicTool {

    private final KbVectorIncrementalUpdateService incrementalUpdateService;
    private final ObjectMapper objectMapper;

    public KbVectorIncrementalTool(
        KbVectorIncrementalUpdateService incrementalUpdateService,
        ObjectMapper objectMapper
    ) {
        this.incrementalUpdateService = incrementalUpdateService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "kb_vector_incremental_update";
    }

    @Override
    public String description() {
        return """
            向量库增量更新：将新文本分块、向量化并写入当前绑定的 PostgreSQL/pgvector。
            去重策略：① 余弦相似度≥配置阈值（默认0.85）视为与已有片段重复，整段丢弃；② 关键词规范签名完全一致视为重复，丢弃；
            ③ 中等相似（默认≥0.5且低于高阈值）时由模型抽取「相对已有片段的纯增量」再入库，避免整段重复。
            action_input 为单行 JSON：knowledgeBaseId（必填，且须出现在会话 knowledgeBaseIds 中）、content（必填，新检索到的正文）。
            """;
    }

    @Override
    public String run(String actionInput, ReactAgentState state) {
        if (actionInput == null || actionInput.isBlank()) {
            return "[Observation] 失败：action_input 为空。请传入 JSON：knowledgeBaseId、content。";
        }
        try {
            ToolInput in = objectMapper.readValue(actionInput.trim(), ToolInput.class);
            if (in.knowledgeBaseId == null) {
                return "[Observation] 失败：缺少 knowledgeBaseId。";
            }
            if (in.content == null || in.content.isBlank()) {
                return "[Observation] 失败：content 为空。";
            }
            var kbIds = ReactAgentState.parseKbIds(
                state.value(ReactAgentState.KB_IDS_JSON).map(Object::toString).orElse("")
            );
            if (kbIds.isEmpty()) {
                return "[Observation] 失败：当前会话未绑定知识库（knowledgeBaseIds）。请先绑定后再增量写入。";
            }

            KbVectorIncrementalResultDTO result = incrementalUpdateService.upsert(
                in.knowledgeBaseId,
                in.content,
                kbIds
            );
            return "[Observation] " + objectMapper.writeValueAsString(result);
        } catch (Exception e) {
            return "[Observation] 增量写入失败：" + e.getMessage();
        }
    }

    @SuppressWarnings("unused")
    private static final class ToolInput {
        public Long knowledgeBaseId;
        public String content;
    }
}
