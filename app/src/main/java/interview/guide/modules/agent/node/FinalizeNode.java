package interview.guide.modules.agent.node;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.prompt.AgentFinalizeAnswerPrompts;
import interview.guide.modules.agent.search.MultiSourceWebSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 收尾节点：综合轨迹输出面向用户的最终自然语言答案。
 */
@Component
public class FinalizeNode implements ReactGraphNode {

    private static final Logger log = LoggerFactory.getLogger(FinalizeNode.class);

    private final ChatClient chatClient;
    private final MultiSourceWebSearchService multiSourceWebSearchService;

    @Value("${app.agent.external.auto-inject-rag-context:true}")
    private boolean autoInjectRagWebContext;

    @Value("${app.agent.external.enabled:true}")
    private boolean externalSearchEnabled;

    public FinalizeNode(ChatClient.Builder chatClientBuilder, MultiSourceWebSearchService multiSourceWebSearchService) {
        this.chatClient = chatClientBuilder.build();
        this.multiSourceWebSearchService = multiSourceWebSearchService;
    }

    @Override
    public Map<String, Object> apply(ReactAgentState state) {
        String answer;
        try {
            boolean injectWeb = autoInjectRagWebContext && externalSearchEnabled;
            String webAugment = "";
            if (injectWeb) {
                try {
                    webAugment = multiSourceWebSearchService.buildAugmentedContextForFinalPrompt(state.userTask());
                } catch (Exception e) {
                    log.warn("收尾阶段自动联网检索失败: {}", e.getMessage());
                    webAugment = "（自动联网检索失败：" + e.getMessage() + "）";
                }
            }
            answer = chatClient.prompt()
                .system(AgentFinalizeAnswerPrompts.systemPrompt(injectWeb))
                .user(AgentFinalizeAnswerPrompts.userPromptFromScratchpad(
                    state.userTask(),
                    state.scratchpad(),
                    webAugment
                ))
                .call()
                .content();
        } catch (Exception e) {
            log.error("收尾生成失败: {}", e.getMessage());
            answer = "生成最终答复时出错：" + e.getMessage();
        }
        if (answer == null || answer.isBlank()) {
            answer = "无法生成有效答复。";
        }

        Map<String, Object> updates = new HashMap<>();
        updates.put(ReactAgentState.FINAL_ANSWER, answer.trim());
        return updates;
    }
}
