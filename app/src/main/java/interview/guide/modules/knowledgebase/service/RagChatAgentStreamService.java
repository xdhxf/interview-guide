package interview.guide.modules.knowledgebase.service;

import interview.guide.modules.agent.graph.ReactAgentGraphFactory;
import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.prompt.AgentFinalizeAnswerPrompts;
import interview.guide.modules.agent.search.MultiSourceWebSearchService;
import lombok.extern.slf4j.Slf4j;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * 问答助手（RAG 会话）流式管道：用户提问后并行执行 ReAct 轨迹（知识库向量检索）与
 * {@link interview.guide.modules.agent.search.MultiSourceWebSearchService} 联网检索，将汇编拼入最终提示词并流式生成答复；无需用户打开独立搜索页。
 */
@Slf4j
@Service
public class RagChatAgentStreamService {

    private final CompiledGraph<ReactAgentState> traceGraph;
    private final ChatClient.Builder chatClientBuilder;
    private final KnowledgeBaseCountService countService;
    private final MultiSourceWebSearchService multiSourceWebSearchService;
    private final boolean autoInjectWebContext;
    private final boolean externalSearchEnabled;

    public RagChatAgentStreamService(
        @Qualifier(ReactAgentGraphFactory.BEAN_TRACE_GRAPH) CompiledGraph<ReactAgentState> traceGraph,
        ChatClient.Builder chatClientBuilder,
        KnowledgeBaseCountService countService,
        MultiSourceWebSearchService multiSourceWebSearchService,
        @Value("${app.agent.external.auto-inject-rag-context:true}") boolean autoInjectWebContext,
        @Value("${app.agent.external.enabled:true}") boolean externalSearchEnabled
    ) {
        this.traceGraph = traceGraph;
        this.chatClientBuilder = chatClientBuilder;
        this.countService = countService;
        this.multiSourceWebSearchService = multiSourceWebSearchService;
        this.autoInjectWebContext = autoInjectWebContext;
        this.externalSearchEnabled = externalSearchEnabled;
    }

    public Flux<String> streamAnswer(List<Long> knowledgeBaseIds, String question) {
        String q = question == null ? "" : question.trim();
        if (q.isBlank()) {
            return Flux.just("抱歉，问题不能为空。");
        }
        List<Long> kbIds = knowledgeBaseIds == null ? List.of() : knowledgeBaseIds;
        if (!kbIds.isEmpty()) {
            countService.updateQuestionCounts(kbIds);
        }

        Map<String, Object> initial = ReactAgentState.initialData(q, kbIds);
        CompletableFuture<String> webAugmentFuture = CompletableFuture.supplyAsync(() -> {
            if (!autoInjectWebContext || !externalSearchEnabled) {
                return "";
            }
            try {
                return multiSourceWebSearchService.buildAugmentedContextForFinalPrompt(q);
            } catch (Exception e) {
                log.warn("自动联网检索失败（已忽略并继续）: {}", e.getMessage());
                return "（自动联网检索失败：" + e.getMessage() + "）";
            }
        });
        final ReactAgentState stateOut;
        try {
            Optional<ReactAgentState> done = traceGraph.invoke(
                GraphInput.args(initial),
                RunnableConfig.builder().build()
            );
            stateOut = done.orElseThrow(() -> new IllegalStateException("智能体轨迹图未返回终态"));
        } catch (Exception e) {
            webAugmentFuture.cancel(true);
            log.error("问答助手 ReAct 轨迹执行失败: {}", e.getMessage(), e);
            return Flux.just("【错误】智能体执行失败：" + e.getMessage());
        }

        String webAugment = "";
        try {
            webAugment = webAugmentFuture.join();
        } catch (Exception e) {
            log.warn("等待联网检索结果异常: {}", e.getMessage());
        }

        String trace = stateOut.scratchpad().stream().collect(Collectors.joining());
        log.debug("问答助手轨迹长度: {} 字符, 联网汇编: {} 字符", trace.length(), webAugment.length());

        ChatClient chatClient = chatClientBuilder.build();
        return chatClient.prompt()
            .system(AgentFinalizeAnswerPrompts.systemPrompt(autoInjectWebContext && externalSearchEnabled))
            .user(AgentFinalizeAnswerPrompts.userPromptFromScratchpad(
                stateOut.userTask(),
                stateOut.scratchpad(),
                webAugment
            ))
            .stream()
            .content()
            .onErrorResume(e -> {
                log.error("问答助手流式收尾失败: {}", e.getMessage(), e);
                return Flux.just("【错误】回答生成失败，请稍后重试。");
            });
    }
}
