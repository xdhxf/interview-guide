package interview.guide.modules.agent.tools;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.interview.model.InterviewAnswerEvaluationDTO;
import interview.guide.modules.interview.service.PerAnswerEvaluationService;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 对模拟面试单题作答做结构化评估，返回 JSON，供智能体根据分数与 nextStepHints 决定后续 RAG / 降难出题等动作。
 */
@Component
public class InterviewAnswerEvaluateTool implements AgentAtomicTool {

    private final PerAnswerEvaluationService perAnswerEvaluationService;
    private final ObjectMapper objectMapper;

    public InterviewAnswerEvaluateTool(
        PerAnswerEvaluationService perAnswerEvaluationService,
        ObjectMapper objectMapper
    ) {
        this.perAnswerEvaluationService = perAnswerEvaluationService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "evaluate_interview_answer";
    }

    @Override
    public String description() {
        return """
            对「单题」模拟面试回答做四维度量化打分（专业度、逻辑、完整性、话术）及本题领域知识点分 categoryKnowledgeScore，列出回答漏洞 gaps/answerVulnerabilities，并结合绑定知识库给出优化话术 optimizedAnswerScript。
            返回 JSON 含 nextStepHints：needKnowledgeSupplement、weakFoundation、logicDisorganized、suggestSimplerQuestion、suggestedRagQueries，供你决定下一步是否调用 rag_retrieve、external_lookup 或生成更简单题目。
            action_input 必须为**单行 JSON 字符串**，字段：question（必填）、userAnswer（必填）、category（可选）、questionType（可选，如 REDIS）、resumeSummary（可选）、questionIndex（可选，默认0）。
            知识库绑定与 HTTP 接口一致：使用当前会话状态中的 knowledgeBaseIds（kb_ids_json）；未绑定时仍可评估但 knowledgeBaseContextUsed 多为 false。
            """;
    }

    @Override
    public String run(String actionInput, ReactAgentState state) {
        if (actionInput == null || actionInput.isBlank()) {
            return "[Observation] 评估失败：action_input 为空。请传入 JSON：question、userAnswer 等。";
        }
        try {
            ToolInput in = objectMapper.readValue(actionInput.trim(), ToolInput.class);
            if (in.question == null || in.question.isBlank()) {
                return "[Observation] 评估失败：JSON 缺少 question。";
            }
            if (in.userAnswer == null || in.userAnswer.isBlank()) {
                return "[Observation] 评估失败：JSON 缺少 userAnswer。";
            }
            int qIdx = in.questionIndex != null ? in.questionIndex : 0;
            String cat = in.category != null ? in.category : "";
            String qType = in.questionType != null ? in.questionType : "UNKNOWN";
            String resume = in.resumeSummary != null ? in.resumeSummary : "";

            var kbIds = ReactAgentState.parseKbIds(
                state.value(ReactAgentState.KB_IDS_JSON).map(Object::toString).orElse("")
            );

            InterviewAnswerEvaluationDTO dto = perAnswerEvaluationService.evaluate(
                qIdx,
                in.question,
                in.userAnswer,
                cat,
                qType,
                resume,
                kbIds
            );
            String json = objectMapper.writeValueAsString(dto);
            return "[Observation] " + json;
        } catch (Exception e) {
            return "[Observation] 评估失败：" + e.getMessage();
        }
    }

    /**
     * 工具入参（JSON）；字段名与 JSON 一致，便于智能体拼装。
     */
    @SuppressWarnings("unused")
    private static final class ToolInput {
        public String question;
        public String userAnswer;
        public String category;
        public String questionType;
        public String resumeSummary;
        public Integer questionIndex;
    }
}
