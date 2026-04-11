package interview.guide.modules.agent.node;

import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.model.EvaluateDecision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 结果评估节点：判断当前轨迹是否足以生成最终答复，驱动迭代或进入收尾。
 */
@Component
public class EvaluateNode implements ReactGraphNode {

    private static final Logger log = LoggerFactory.getLogger(EvaluateNode.class);

    private final ChatClient chatClient;
    private final StructuredOutputInvoker structuredOutputInvoker;
    private final BeanOutputConverter<EvaluateDecision> outputConverter = new BeanOutputConverter<>(EvaluateDecision.class);

    @Value("${app.agent.external.auto-inject-rag-context:true}")
    private boolean autoInjectRagWebContext;

    @Value("${app.agent.external.enabled:true}")
    private boolean externalSearchEnabled;

    public EvaluateNode(ChatClient.Builder chatClientBuilder, StructuredOutputInvoker structuredOutputInvoker) {
        this.chatClient = chatClientBuilder.build();
        this.structuredOutputInvoker = structuredOutputInvoker;
    }

    @Override
    public Map<String, Object> apply(ReactAgentState state) {
        String trace = state.scratchpad().stream().collect(Collectors.joining());
        String lastObs = state.value(ReactAgentState.LAST_OBSERVATION).map(Object::toString).orElse("");

        String system = autoInjectRagWebContext && externalSearchEnabled
            ? """
            你是质量控制评估器。根据【用户任务】与【ReAct 轨迹】判断是否已具备足够信息生成准确、完整的最终中文答复。
            仅输出 JSON（结构见格式说明）。sufficient=true 表示可以收尾；false 表示需要继续思考/调用工具。
            不要编造未出现在轨迹中的事实。
            联网检索已由服务端在用户提问后自动完成并交给收尾模型（不在本轨迹中）；不要求轨迹中出现 external_lookup。
            知识库片段（rag_retrieve）只作背景，不要求「命中丰富」即可收尾。
            """
            : """
            你是质量控制评估器。根据【用户任务】与【ReAct 轨迹】判断是否已具备足够信息生成准确、完整的最终中文答复。
            仅输出 JSON（结构见格式说明）。sufficient=true 表示可以收尾；false 表示需要继续思考/调用工具。
            不要编造未出现在轨迹中的事实。
            若任务涉及时效性招考/岗位/公告信息：轨迹中应已尝试 external_lookup，或已出现「外部查询未启用」等明确说明；否则倾向 sufficient=false 并提示需外部检索。
            知识库片段（rag_retrieve）只作背景，不要求「命中丰富」即可收尾，但招聘类问题仍应满足上述外部检索规则。
            """;
        String user = """
            【用户任务】
            %s

            【最近工具输出】
            %s

            【完整轨迹】
            %s
            """.formatted(state.userTask(), lastObs.isBlank() ? "（无）" : lastObs, trace.isBlank() ? "（无）" : trace);

        String systemWithFormat = system + "\n\n" + outputConverter.getFormat();
        EvaluateDecision ev = structuredOutputInvoker.invoke(
            chatClient,
            systemWithFormat,
            user,
            outputConverter,
            ErrorCode.AI_SERVICE_ERROR,
            "智能体评估节点失败：",
            "ReAct-evaluate",
            log
        );

        String assessment = ev.assessment() == null ? "" : ev.assessment().trim();
        boolean sufficient = ev.sufficient();

        Map<String, Object> updates = new HashMap<>();
        updates.put(ReactAgentState.SCRATCHPAD, "Evaluation: " + assessment + "\n");
        updates.put(ReactAgentState.ROUTE_AFTER_EVAL, sufficient ? ReactAgentState.EDGE_FINALIZE : ReactAgentState.EDGE_REPEAT);
        return updates;
    }
}
