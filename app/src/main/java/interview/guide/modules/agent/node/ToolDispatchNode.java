package interview.guide.modules.agent.node;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.tools.AgentAtomicTool;
import interview.guide.modules.agent.tools.AgentToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 工具调度节点：按思考节点写入的工具名执行原子工具并写回 Observation。
 */
@Component
public class ToolDispatchNode implements ReactGraphNode {

    private static final Logger log = LoggerFactory.getLogger(ToolDispatchNode.class);

    private final AgentToolRegistry registry;

    public ToolDispatchNode(AgentToolRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Map<String, Object> apply(ReactAgentState state) {
        String name = state.value(ReactAgentState.PENDING_TOOL_NAME).map(Object::toString).orElse("").trim();
        String input = state.value(ReactAgentState.PENDING_TOOL_INPUT).map(Object::toString).orElse("");

        Optional<AgentAtomicTool> tool = registry.find(name);
        String observation;
        if (name.isEmpty()) {
            observation = "[Observation] 未指定工具名。";
        } else if (tool.isEmpty()) {
            observation = "[Observation] 未知工具 '" + name + "'。请使用可用工具之一。";
        } else {
            try {
                observation = tool.get().run(input, state);
                log.debug("工具 {} 执行完成", name);
            } catch (Exception e) {
                log.warn("工具 {} 执行异常: {}", name, e.getMessage());
                observation = "[Observation] 工具执行异常：" + e.getMessage();
            }
        }

        Map<String, Object> updates = new HashMap<>();
        updates.put(ReactAgentState.LAST_OBSERVATION, observation);
        updates.put(ReactAgentState.SCRATCHPAD, observation + "\n");
        return updates;
    }
}
