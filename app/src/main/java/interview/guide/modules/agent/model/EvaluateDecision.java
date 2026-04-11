package interview.guide.modules.agent.model;

/**
 * 评估节点结构化输出：决定是否继续迭代或进入收尾。
 */
public record EvaluateDecision(
    String assessment,
    boolean sufficient
) {
}
