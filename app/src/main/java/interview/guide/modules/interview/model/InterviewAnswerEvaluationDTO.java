package interview.guide.modules.interview.model;

import java.util.List;

/**
 * 单题面试作答的结构化评估结果，供前端展示与智能体路由决策（RAG / 降难出题等）。
 */
public record InterviewAnswerEvaluationDTO(
    int questionIndex,
    String category,
    String questionType,
    int professionalismScore,
    int logicScore,
    int completenessScore,
    int rhetoricScore,
    int categoryKnowledgeScore,
    List<String> gaps,
    List<String> answerVulnerabilities,
    String optimizedAnswerScript,
    boolean knowledgeBaseContextUsed,
    NextStepHints nextStepHints
) {

    public record NextStepHints(
        boolean needKnowledgeSupplement,
        boolean weakFoundation,
        boolean logicDisorganized,
        boolean suggestSimplerQuestion,
        List<String> suggestedRagQueries
    ) {}
}
