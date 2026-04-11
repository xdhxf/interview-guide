package interview.guide.modules.agent.tools;

import interview.guide.modules.agent.graph.ReactAgentState;
import interview.guide.modules.agent.search.MultiSourceWebSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 外部信息查询：优先多源 SearXNG（官网招聘/牛客/小红书等）；否则可回落到单一 HTTP 端点。
 */
@Component
@RequiredArgsConstructor
public class ExternalInfoTool implements AgentAtomicTool {

    private final MultiSourceWebSearchService multiSourceWebSearchService;

    private final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    @Value("${app.agent.external.base-url:}")
    private String baseUrl;

    @Value("${app.agent.external.enabled:true}")
    private boolean enabled;

    @Value("${app.agent.external.auto-inject-rag-context:true}")
    private boolean autoInjectRagWebContext;

    @Override
    public String name() {
        return "external_lookup";
    }

    @Override
    public String description() {
        return "实时外部检索（多源：官网招聘/牛客/小红书等，经 SearXNG 元搜索）：用于最新招考公告、招聘公示、岗位要求与时间节点等；action_input 为检索关键词。未启用或未配置时返回说明，禁止编造网页内容。";
    }

    @Override
    public String run(String actionInput, ReactAgentState state) {
        if (!enabled) {
            return "[Observation] 外部查询未启用（app.agent.external.enabled=false）。"
                + " 请使用 rag_retrieve 或在配置中开启外部检索后再试。";
        }
        if (autoInjectRagWebContext) {
            return "[Observation] 联网检索已由服务端在用户提问后自动完成，结果已附在收尾模型的「联网检索汇编」中；"
                + "请勿重复调用 external_lookup，请使用 rag_retrieve 补充知识库或 finish。";
        }
        String q = actionInput == null ? "" : actionInput.trim();
        if (q.isEmpty()) {
            return "[Observation] external_lookup 需要非空的 action_input（查询关键词或编码后的查询串）。";
        }
        if (multiSourceWebSearchService.isSearxConfigured()) {
            return multiSourceWebSearchService.buildAgentObservationMarkdown(q);
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            return "[Observation] 未配置多源检索（app.agent.external.searx-base-url）也未配置单一端点（app.agent.external.base-url）。"
                + " 请至少配置其一后重试。";
        }
        try {
            String url = baseUrl.contains("{query}")
                ? baseUrl.replace("{query}", java.net.URLEncoder.encode(q, StandardCharsets.UTF_8))
                : baseUrl + (baseUrl.contains("?") ? "&" : "?") + "q=" + java.net.URLEncoder.encode(q, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String body = response.body();
            if (body == null) {
                body = "";
            }
            int max = 8000;
            if (body.length() > max) {
                body = body.substring(0, max) + "\n...[truncated]";
            }
            return "[Observation] HTTP " + response.statusCode() + " 响应正文：\n" + body;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "[Observation] 外部请求被中断。";
        } catch (Exception e) {
            return "[Observation] 外部请求失败：" + e.getMessage();
        }
    }
}
