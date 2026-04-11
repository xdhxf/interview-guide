package interview.guide.modules.agent.tools;

import interview.guide.modules.agent.graph.ReactAgentState;

/**
 * 原子工具：由工具调度节点按名称调用，便于扩展注册。
 */
public interface AgentAtomicTool {

    String name();

    String description();

    String run(String actionInput, ReactAgentState state);
}
