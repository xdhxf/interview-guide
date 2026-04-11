package interview.guide.modules.agent.model;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 思考节点结构化输出：对应 ReAct 中的 Thought + Action。
 */
public record ThinkDecision(
    String thought,
    String action,
    @JsonProperty("action_input") String actionInput
) {
}
