package interview.guide.modules.agent.service;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.model.ReactAgentResult;
import interview.guide.modules.agent.graph.ReactAgentGraphFactory;
import lombok.extern.slf4j.Slf4j;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 运行 LangGraph4j 编译后的 ReAct 智能体，封装同步调用入口。
 */
@Slf4j
@Service
public class ReactAgentService {

    private final CompiledGraph<ReactAgentState> reactAgentGraph;

    public ReactAgentService(
        @Qualifier(ReactAgentGraphFactory.BEAN_FULL_GRAPH) CompiledGraph<ReactAgentState> reactAgentGraph
    ) {
        this.reactAgentGraph = reactAgentGraph;
    }

    /**
     * 执行多步 ReAct：思考 → 可选工具 → 评估迭代 → 收尾答案。
     *
     * @param userTask          用户任务描述或问题
     * @param knowledgeBaseIds  绑定的知识库 ID（供 rag_retrieve 使用，可为空）
     */
    public ReactAgentResult run(String userTask, List<Long> knowledgeBaseIds) {
        Map<String, Object> initial = ReactAgentState.initialData(userTask, knowledgeBaseIds);
        try {
            Optional<ReactAgentState> done = reactAgentGraph.invoke(
                GraphInput.args(initial),
                RunnableConfig.builder().build()
            );
            ReactAgentState out = done.orElseThrow(() -> new IllegalStateException("图执行未返回终态"));
            String answer = out.value(ReactAgentState.FINAL_ANSWER).map(Object::toString).orElse("");
            List<String> pad = new ArrayList<>(out.scratchpad());
            int steps = out.iteration();
            return new ReactAgentResult(answer, List.copyOf(pad), steps);
        } catch (Exception e) {
            log.error("ReAct 智能体执行失败: {}", e.getMessage(), e);
            return new ReactAgentResult("智能体执行失败：" + e.getMessage(), List.of(), 0);
        }
    }
}
