package interview.guide.modules.agent.graph;

import interview.guide.modules.agent.node.EvaluateNode;
import interview.guide.modules.agent.node.FinalizeNode;
import interview.guide.modules.agent.node.ThinkNode;
import interview.guide.modules.agent.node.ReactGraphNode;
import interview.guide.modules.agent.node.ToolDispatchNode;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.NodeAction;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * 构建 ReAct 范式状态图：思考 →（工具调度 ↔ 评估）迭代 → 收尾。
 */
@Configuration
public class ReactAgentGraphFactory {

    public static final String NODE_THINK = "think";
    public static final String NODE_TOOL_DISPATCH = "tool_dispatch";
    public static final String NODE_EVALUATE = "evaluate";
    public static final String NODE_FINALIZE = "finalize";

    private final ThinkNode thinkNode;
    private final ToolDispatchNode toolDispatchNode;
    private final EvaluateNode evaluateNode;
    private final FinalizeNode finalizeNode;

    public ReactAgentGraphFactory(
        ThinkNode thinkNode,
        ToolDispatchNode toolDispatchNode,
        EvaluateNode evaluateNode,
        FinalizeNode finalizeNode
    ) {
        this.thinkNode = thinkNode;
        this.toolDispatchNode = toolDispatchNode;
        this.evaluateNode = evaluateNode;
        this.finalizeNode = finalizeNode;
    }

    public static final String BEAN_FULL_GRAPH = "reactAgentFullGraph";
    public static final String BEAN_TRACE_GRAPH = "reactAgentTraceGraph";

    /**
     * 完整图：含收尾节点，一次性生成最终答案（同步）。
     */
    @Bean(name = BEAN_FULL_GRAPH)
    public CompiledGraph<ReactAgentState> reactAgentFullGraph() {
        try {
            return buildGraph(true);
        } catch (GraphStateException e) {
            throw new IllegalStateException("ReAct 智能体状态图编译失败", e);
        }
    }

    /**
     * 轨迹图：在需要收尾时直接结束，由调用方自行流式生成最终答案。
     */
    @Bean(name = BEAN_TRACE_GRAPH)
    public CompiledGraph<ReactAgentState> reactAgentTraceGraph() {
        try {
            return buildGraph(false);
        } catch (GraphStateException e) {
            throw new IllegalStateException("ReAct 智能体轨迹图编译失败", e);
        }
    }

    private CompiledGraph<ReactAgentState> buildGraph(boolean includeFinalize) throws GraphStateException {
        StateGraph<ReactAgentState> graph = new StateGraph<>(ReactAgentState.SCHEMA, ReactAgentState::new);
        graph.addNode(NODE_THINK, node_async(asNodeAction(thinkNode)));
        graph.addNode(NODE_TOOL_DISPATCH, node_async(asNodeAction(toolDispatchNode)));
        graph.addNode(NODE_EVALUATE, node_async(asNodeAction(evaluateNode)));
        if (includeFinalize) {
            graph.addNode(NODE_FINALIZE, node_async(asNodeAction(finalizeNode)));
        }
        graph.addEdge(START, NODE_THINK);
        String afterThinkFinish = includeFinalize ? NODE_FINALIZE : END;
        graph.addConditionalEdges(
            NODE_THINK,
            (ReactAgentState state) -> CompletableFuture.completedFuture(
                state.routeAfterThink()
                    .filter(r -> ReactAgentState.EDGE_TOOL.equals(r))
                    .map(r -> ReactAgentState.EDGE_TOOL)
                    .orElse(ReactAgentState.EDGE_FINISH)
            ),
            Map.of(
                ReactAgentState.EDGE_TOOL, NODE_TOOL_DISPATCH,
                ReactAgentState.EDGE_FINISH, afterThinkFinish
            )
        );
        graph.addEdge(NODE_TOOL_DISPATCH, NODE_EVALUATE);
        String afterEvalFinalize = includeFinalize ? NODE_FINALIZE : END;
        graph.addConditionalEdges(
            NODE_EVALUATE,
            (ReactAgentState state) -> CompletableFuture.completedFuture(
                state.routeAfterEval()
                    .filter(r -> ReactAgentState.EDGE_REPEAT.equals(r))
                    .map(r -> ReactAgentState.EDGE_REPEAT)
                    .orElse(ReactAgentState.EDGE_FINALIZE)
            ),
            Map.of(
                ReactAgentState.EDGE_REPEAT, NODE_THINK,
                ReactAgentState.EDGE_FINALIZE, afterEvalFinalize
            )
        );
        if (includeFinalize) {
            graph.addEdge(NODE_FINALIZE, END);
        }
        return graph.compile(CompileConfig.builder().recursionLimit(48).build());
    }

    private static NodeAction<ReactAgentState> asNodeAction(ReactGraphNode node) {
        return node::apply;
    }
}
