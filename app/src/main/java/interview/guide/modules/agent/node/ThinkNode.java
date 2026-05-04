package interview.guide.modules.agent.node;

import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.model.ThinkDecision;
import interview.guide.modules.agent.tools.AgentToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 思考节点：产生 ReAct 风格的结构化决策（下一动作或结束工具循环）。
 */
@Component
public class ThinkNode implements ReactGraphNode {

    private static final Logger log = LoggerFactory.getLogger(ThinkNode.class);

    private final ChatClient chatClient;
    private final StructuredOutputInvoker structuredOutputInvoker;
    private final BeanOutputConverter<ThinkDecision> outputConverter = new BeanOutputConverter<>(ThinkDecision.class);
    private final AgentToolRegistry toolRegistry;
    private final int maxIterations;

    @Value("${app.agent.external.auto-inject-rag-context:true}")
    private boolean autoInjectRagWebContext;

    @Value("${app.agent.external.enabled:true}")
    private boolean externalSearchEnabled;

    public ThinkNode(
        ChatClient.Builder chatClientBuilder,
        StructuredOutputInvoker structuredOutputInvoker,
        AgentToolRegistry toolRegistry,
        @Value("${app.agent.max-iterations:8}") int maxIterations
    ) {
        this.chatClient = chatClientBuilder.build();
        this.structuredOutputInvoker = structuredOutputInvoker;
        this.toolRegistry = toolRegistry;
        this.maxIterations = Math.max(1, maxIterations);
    }

    @Override
    public Map<String, Object> apply(ReactAgentState state) {
        int nextIter = state.iteration() + 1;
        if (nextIter > maxIterations) {
            log.warn("ReAct 达到最大迭代次数 {}，强制结束工具链", maxIterations);
            Map<String, Object> forced = new HashMap<>();
            forced.put(ReactAgentState.ITERATION, nextIter);
            forced.put(ReactAgentState.SCRATCHPAD,
                "Thought: 已达最大步数限制，不再调用工具，直接进入评估/收尾。\n");
            forced.put(ReactAgentState.ROUTE_AFTER_THINK, ReactAgentState.EDGE_FINISH);
            forced.put(ReactAgentState.PENDING_TOOL_NAME, "");
            forced.put(ReactAgentState.PENDING_TOOL_INPUT, "");
            return forced;
        }

        String scratchText = state.scratchpad().stream().collect(Collectors.joining());
        String system = buildThinkSystemPrompt();
        String toolList = autoInjectRagWebContext && externalSearchEnabled
            ? toolRegistry.describeToolsForPromptExcluding(Set.of("external_lookup"))
            : toolRegistry.describeToolsForPrompt();
        String user = buildUserPrompt(state.userTask(), scratchText, toolList);
        String systemWithFormat = system + "\n\n" + outputConverter.getFormat();

        ThinkDecision decision = structuredOutputInvoker.invoke(
            chatClient,
            systemWithFormat,
            user,
            outputConverter,
            ErrorCode.AI_SERVICE_ERROR,
            "智能体思考节点失败：",
            "ReAct-think",
            log
        );

        String thought = decision.thought() == null ? "" : decision.thought().trim();
        String action = decision.action() == null ? "finish" : decision.action().trim().toLowerCase();
        String actionInput = decision.actionInput() == null ? "" : decision.actionInput().trim();

        Map<String, Object> updates = new HashMap<>();
        updates.put(ReactAgentState.ITERATION, nextIter);
        updates.put(ReactAgentState.SCRATCHPAD, "Thought: " + thought + "\nAction: " + action + "\n");

        if ("finish".equals(action)) {
            updates.put(ReactAgentState.ROUTE_AFTER_THINK, ReactAgentState.EDGE_FINISH);
            updates.put(ReactAgentState.PENDING_TOOL_NAME, "");
            updates.put(ReactAgentState.PENDING_TOOL_INPUT, "");
        } else {
            updates.put(ReactAgentState.ROUTE_AFTER_THINK, ReactAgentState.EDGE_TOOL);
            updates.put(ReactAgentState.PENDING_TOOL_NAME, action);
            updates.put(ReactAgentState.PENDING_TOOL_INPUT, actionInput);
        }
        return updates;
    }

    private String buildThinkSystemPrompt() {
        if (autoInjectRagWebContext && externalSearchEnabled) {
            return """
                你是采用 ReAct 范式的规划器。根据【用户任务】与【已有轨迹】决定下一步。
                只能输出 JSON（结构见格式说明），不要 Markdown。
                规则：
                1) action 必须是下列之一：evaluate_interview_answer、rag_retrieve、kb_vector_incremental_update、finish。（联网检索已由服务端在用户提问后自动完成并交给收尾模型，**禁止**再使用 external_lookup。）
                2) evaluate_interview_answer：对**模拟面试单题回答**做四维度打分与知识点分，输出 JSON（含 nextStepHints：needKnowledgeSupplement、weakFoundation、logicDisorganized、suggestSimplerQuestion、suggestedRagQueries）。当用户任务包含面试答题讲评、指出漏洞、优化话术、判断是否需要补知识点或降难练习时，应**优先**调用；action_input 为单行 JSON，字段见工具说明（question、userAnswer 必填）。
                3) rag_retrieve：从绑定知识库取向量检索片段；若 evaluate_interview_answer 的 suggestedRagQueries 非空，可据此逐条或合并检索。若已绑定知识库且任务仍需增强上下文，应优先于 finish 调用（无结果也可继续）。
                4) kb_vector_incremental_update：当「联网检索汇编」或任务中出现**新的**招聘要求、面经要点、考点信息且用户希望沉淀到绑定的知识库时调用；将正文增量写入 pgvector（自动去重与局部合并）。action_input 为 JSON：knowledgeBaseId、content（须为会话已绑定的知识库 ID）。
                5) 招聘、校招、面经、岗位、公告等时效信息主要由收尾模型结合「自动联网检索汇编」处理；若需持久化到知识库，在 rag/评估之后可再调用 kb_vector_incremental_update。
                6) 已可回答或无需再查时 action 填 finish，action_input 可空。
                7) 不要编造工具未返回的事实。
                """;
        }
        return """
            你是采用 ReAct 范式的规划器。根据【用户任务】与【已有轨迹】决定下一步。
            只能输出 JSON（结构见格式说明），不要 Markdown。
            规则：
            1) action 必须是下列之一：evaluate_interview_answer、rag_retrieve、external_lookup、kb_vector_incremental_update、finish。
            2) evaluate_interview_answer：对**模拟面试单题回答**结构化评分并给出优化话术与路由信号（见工具说明）。用户要求讲评面试作答、找漏洞、判断基础是否薄弱时**优先**调用；action_input 为单行 JSON（question、userAnswer 必填）。
            3) rag_retrieve：从绑定知识库取向量检索片段，仅用于**增强上下文**；可结合 evaluate_interview_answer 返回的 suggestedRagQueries。若已绑定知识库且仍需增强上下文，应优先于 finish 调用（无结果也可继续）。
            4) external_lookup：通过可配置 HTTP 端点做**实时检索**，用于最新招考公告、招聘公示、岗位/报名条件、时间节点等；action_input 为精简检索关键词（可含地区或单位名）。
            5) kb_vector_incremental_update：将实时检索或整理出的**新**招聘/面经正文增量写入绑定知识库的向量表（去重与局部合并见工具说明）。action_input 为 JSON：knowledgeBaseId、content。
            6) 当用户问题涉及招聘、报考、公告、岗位、简章、报名、笔试面试安排等**时效性**信息时，在 rag_retrieve 之后必须至少尝试一次 external_lookup；若轨迹中已出现「外部查询未启用」类说明，则不要再重复调用 external_lookup，可 finish。
            7) 已可回答或无需再查时 action 填 finish，action_input 可空。
            8) 不要编造工具未返回的事实；综合多源观测后再交由收尾模型生成答案。
            """;
    }

    private static String buildUserPrompt(String task, String scratchSoFar, String toolList) {
        return """
            【可用工具】
            %s

            【用户任务】
            %s

            【已有轨迹】
            %s
            """.formatted(toolList, task, scratchSoFar.isBlank() ? "（尚无）" : scratchSoFar);
    }
}
