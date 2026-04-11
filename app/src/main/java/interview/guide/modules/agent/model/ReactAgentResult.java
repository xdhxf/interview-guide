package interview.guide.modules.agent.model;

import java.util.List;

/**
 * 一次智能体运行的对外结果。
 */
public record ReactAgentResult(
    String finalAnswer,
    List<String> scratchpad,
    int stepsUsed
) {
}
