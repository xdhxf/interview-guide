package interview.guide.modules.agent.node;

import interview.guide.modules.agent.graph.ReactAgentState;

import java.util.Map;

/**
 * 本模块节点契约（与 LangGraph4j {@code NodeAction} 签名一致），避免业务节点类直接依赖 {@code org.bsc}。
 */
@FunctionalInterface
public interface ReactGraphNode {

    Map<String, Object> apply(ReactAgentState state);
}
