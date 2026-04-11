package interview.guide.modules.agent.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import interview.guide.modules.agent.dto.RealtimeSearchDtos.RealtimeSearchHit;
import interview.guide.modules.agent.dto.RealtimeSearchDtos.RealtimeSearchResponse;
import interview.guide.modules.agent.dto.RealtimeSearchDtos.RealtimeSearchSection;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * 通过 SearXNG 元搜索并行检索：企业招聘站/官网、牛客、小红书等。
 * 需在配置中提供 {@code app.agent.external.searx-base-url}（例如自建或可信的 SearX 实例）。
 */
@Slf4j
@Service
public class MultiSourceWebSearchService {

    private static final String UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";

    /** Spring Boot 4 + webmvc 未必注册 ObjectMapper Bean，此处自建实例即可满足 JSON 解析。 */
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(8))
        .build();

    @Value("${app.agent.external.searx-base-url:http://127.0.0.1:8088}")
    private String searxBaseUrl;

    @Value("${app.agent.external.enabled:true}")
    private boolean externalEnabled;

    @Value("${app.agent.external.search-per-channel:8}")
    private int perChannel;

    @Value("${app.agent.external.request-timeout-seconds:14}")
    private int requestTimeoutSeconds;

    @Value("${app.agent.external.final-prompt-web-max-chars:12000}")
    private int finalPromptWebMaxChars;

    public boolean isSearxConfigured() {
        return searxBaseUrl != null && !searxBaseUrl.trim().isEmpty();
    }

    public RealtimeSearchResponse searchGrouped(String rawQuery) {
        String q = normalizeQuery(rawQuery);
        if (q.isEmpty()) {
            return new RealtimeSearchResponse(
                "",
                externalEnabled,
                isSearxConfigured(),
                false,
                "请输入检索关键词。",
                List.of(),
                List.of()
            );
        }
        if (!externalEnabled) {
            return new RealtimeSearchResponse(
                q,
                false,
                false,
                false,
                "未开启联网检索。",
                List.of(),
                List.of()
            );
        }
        if (!isSearxConfigured()) {
            return new RealtimeSearchResponse(
                q,
                true,
                false,
                false,
                "未配置 SearXNG 根地址。请在配置中填写 searx-base-url（无尾斜杠），或设置环境变量 APP_AGENT_EXTERNAL_SEARX_BASE_URL。",
                List.of(),
                List.of()
            );
        }

        boolean searxReachable = probeSearxReachable();

        List<ChannelSpec> channels = List.of(
            new ChannelSpec(
                "OFFICIAL",
                "官网 / 招聘门户",
                q + " (招聘 OR 校招 OR careers OR jobs OR campus) -site:zhihu.com"
            ),
            new ChannelSpec("NOWCODER", "牛客", q + " site:nowcoder.com"),
            new ChannelSpec("XHS", "小红书", q + " site:xiaohongshu.com")
        );

        List<CompletableFuture<RealtimeSearchSection>> futures = channels.stream()
            .map(ch -> CompletableFuture.supplyAsync(() -> fetchChannel(ch)))
            .toList();

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();

        List<RealtimeSearchSection> sections = futures.stream()
            .map(CompletableFuture::join)
            .collect(Collectors.toCollection(ArrayList::new));

        dedupeAcrossSections(sections);

        long hitCount = sections.stream().mapToLong(s -> s.hits().size()).sum();
        // 分渠道 + site: 在引擎未就绪/网络受限时常返回空；再用无 site 限定的综合检索兜底
        if (hitCount == 0) {
            log.info("SearX 分渠道无命中，尝试综合检索: query={}", q);
            RealtimeSearchSection broad = fetchChannel(new ChannelSpec("BROAD", "综合检索", q));
            if (!broad.hits().isEmpty()) {
                sections = new ArrayList<>(sections);
                sections.add(broad);
                dedupeAcrossSections(sections);
                hitCount = sections.stream().mapToLong(s -> s.hits().size()).sum();
            } else {
                log.warn("SearX 综合检索仍无命中，请检查容器日志与出站网络（搜索引擎插件是否可用）");
            }
        }

        String msg;
        if (hitCount > 0) {
            msg = "已从各渠道拉取检索摘要（结果以原网页为准）。";
        } else if (!searxReachable) {
            msg = "后端无法访问 SearXNG。请确认 searx-base-url 与实例一致：docker compose 默认 http://127.0.0.1:8088；若 SearX 开在本机 8081 请设环境变量 APP_AGENT_EXTERNAL_SEARX_BASE_URL=http://127.0.0.1:8081。WSL2 内跑 Spring 时可改为 Windows 宿主机 IP。修改 settings.yml 后请 docker compose up -d searxng --force-recreate。";
        } else {
            msg = "已连上 SearXNG，但未检索到条目。多为容器出站网络受限、搜索引擎被墙或超时；请 docker logs interview-searxng 查看引擎错误。请确认 docker/searxng/settings.yml 已挂载且含 json 格式，修改后执行 docker compose up -d searxng --force-recreate。";
        }

        return new RealtimeSearchResponse(
            q,
            true,
            true,
            searxReachable,
            msg,
            sections,
            List.of()
        );
    }

    /**
     * 问答收尾：在用户提问后自动拉取多源网页摘要，与知识库轨迹一并交给大模型（有长度上限）。
     */
    public String buildAugmentedContextForFinalPrompt(String rawQuery) {
        return buildAugmentedContextForPrompt(rawQuery, Math.max(2000, finalPromptWebMaxChars));
    }

    /**
     * 按指定最大字符数构建联网摘要（供模拟面试岗位检索等场景复用）。
     */
    public String buildAugmentedContextForPrompt(String rawQuery, int maxChars) {
        if (!externalEnabled) {
            return "";
        }
        String q = normalizeQuery(rawQuery);
        if (q.isBlank()) {
            return "";
        }
        int cap = Math.max(500, maxChars);
        RealtimeSearchResponse r = searchGrouped(q);
        if (!responseHasAnyHit(r)) {
            return trimToMaxChars(
                "(联网检索暂无可引用摘要：请确认 SearXNG 已运行且 app.agent.external.searx-base-url 可访问。)\n",
                cap
            );
        }
        StringBuilder sb = new StringBuilder();
        sb.append("检索关键词：`").append(r.query()).append("`\n\n");
        appendGroupedMarkdownBody(sb, r, perChannel, false, false);
        return trimToMaxChars(sb.toString(), cap);
    }

    /**
     * 供 ReAct external_lookup 使用的纯文本汇总（Markdown 列表）。
     */
    public String buildAgentObservationMarkdown(String rawQuery) {
        if (!externalEnabled) {
            return "[Observation] 外部查询未启用（app.agent.external.enabled=false）。";
        }
        if (!isSearxConfigured()) {
            return "[Observation] 未配置 SearXNG 根地址，无法执行多源实时检索。请在配置中填写 searx-base-url 后重试。";
        }
        RealtimeSearchResponse r = searchGrouped(rawQuery);
        StringBuilder sb = new StringBuilder();
        sb.append("[Observation] 多源实时检索（SearXNG），关键词：").append(r.query()).append("\n\n");
        appendGroupedMarkdownBody(sb, r, perChannel, true, false);
        return sb.toString();
    }

    private static boolean responseHasAnyHit(RealtimeSearchResponse r) {
        return r.sections().stream().anyMatch(s -> !s.hits().isEmpty());
    }

    /**
     * @param emptySectionPlaceholder 为 true 时无结果渠道写「（无结果）」
     * @param includeFallbackLinks 是否附加手动检索链接（大模型上下文应传 false）
     */
    private void appendGroupedMarkdownBody(
        StringBuilder sb,
        RealtimeSearchResponse r,
        int maxHitsPerSection,
        boolean emptySectionPlaceholder,
        boolean includeFallbackLinks
    ) {
        for (RealtimeSearchSection sec : r.sections()) {
            sb.append("### ").append(sec.label()).append("\n");
            if (sec.hits().isEmpty()) {
                if (emptySectionPlaceholder) {
                    sb.append("_（无结果）_\n\n");
                }
                continue;
            }
            int n = 0;
            for (RealtimeSearchHit h : sec.hits()) {
                if (n++ >= maxHitsPerSection) {
                    break;
                }
                sb.append("- **").append(escapeMd(h.title())).append("**  ")
                    .append(h.url()).append("\n");
                if (h.snippet() != null && !h.snippet().isBlank()) {
                    sb.append("  ").append(escapeMd(oneLine(h.snippet(), 280))).append("\n");
                }
            }
            sb.append("\n");
        }
        if (includeFallbackLinks && !r.fallbackLinks().isEmpty()) {
            sb.append("### 手动检索入口\n");
            for (RealtimeSearchHit h : r.fallbackLinks()) {
                sb.append("- ").append(h.title()).append(": ").append(h.url()).append("\n");
            }
        }
    }

    private static String trimToMaxChars(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "\n\n...[联网检索汇编已截断]";
    }

    private RealtimeSearchSection fetchChannel(ChannelSpec ch) {
        Exception last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                if (attempt > 1) {
                    Thread.sleep(400L * (attempt - 1));
                }
                return fetchChannelOnce(ch);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("SearX interrupted channel={}", ch.id());
                return new RealtimeSearchSection(ch.id(), ch.label(), ch.searxQuery(), List.of());
            } catch (Exception e) {
                last = e;
                log.warn("SearX attempt {}/3 channel={}: {}", attempt, ch.id(), e.getMessage());
            }
        }
        if (last != null) {
            log.warn("SearX 放弃 channel={}，最后错误: {}", ch.id(), last.getMessage());
        }
        return new RealtimeSearchSection(ch.id(), ch.label(), ch.searxQuery(), List.of());
    }

    private boolean probeSearxReachable() {
        String base = searxBaseUrl.trim().replaceAll("/+$", "");
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(base + "/"))
                .timeout(Duration.ofSeconds(3))
                .header("User-Agent", UA)
                .GET()
                .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            int code = response.statusCode();
            boolean ok = code >= 200 && code < 400;
            if (!ok) {
                log.warn("SearX 探测异常 HTTP {} base={}", code, base);
            }
            return ok;
        } catch (Exception e) {
            log.warn("SearX 探测失败 base={}: {}", base, e.getMessage());
            return false;
        }
    }

    private String buildJsonSearchUrl(String base, String searxQuery) {
        String enc = URLEncoder.encode(searxQuery, StandardCharsets.UTF_8);
        return base + "/search?q=" + enc + "&format=json&categories=general&language=zh";
    }

    private RealtimeSearchSection fetchChannelOnce(ChannelSpec ch) throws Exception {
        String base = searxBaseUrl.trim().replaceAll("/+$", "");
        String url = buildJsonSearchUrl(base, ch.searxQuery());
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(Duration.ofSeconds(Math.max(5, requestTimeoutSeconds)))
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/javascript;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .GET()
            .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String hint = "";
            if (response.statusCode() == 403) {
                hint = "（常见原因：SearXNG 未在 settings.yml 的 search.formats 中启用 json，请使用项目 docker/searxng/settings.yml 挂载后重启容器）";
            }
            String body = response.body();
            String clip = body == null ? "" : body.substring(0, Math.min(200, body.length())).replace('\n', ' ');
            log.warn("SearX HTTP {} {}{} bodySnippet={}", response.statusCode(), ch.id(), hint, clip);
            throw new IllegalStateException("HTTP " + response.statusCode() + hint);
        }
        List<RealtimeSearchHit> hits = parseSearxJson(response.body(), ch.id());
        return new RealtimeSearchSection(ch.id(), ch.label(), ch.searxQuery(), hits);
    }

    private List<RealtimeSearchHit> parseSearxJson(String body, String channelId) throws Exception {
        JsonNode root = objectMapper.readTree(body);
        JsonNode results = root.get("results");
        if (results == null || !results.isArray()) {
            log.debug("SearX JSON 无 results 数组 channel={}", channelId);
            return List.of();
        }
        if (results.isEmpty()) {
            JsonNode unresponsive = root.get("unresponsive_engines");
            if (unresponsive != null && !unresponsive.isNull() && unresponsive.size() > 0) {
                log.warn("SearX 返回空结果且存在无响应引擎 channel={} unresponsive={}", channelId, unresponsive);
            }
        }
        List<RealtimeSearchHit> list = new ArrayList<>();
        for (JsonNode n : results) {
            String title = text(n, "title");
            String url = text(n, "url");
            if (url == null || url.isBlank()) {
                continue;
            }
            String snippet = firstNonBlank(
                text(n, "content"),
                text(n, "snippet"),
                text(n, "body"),
                text(n, "description")
            );
            list.add(new RealtimeSearchHit(
                title == null || title.isBlank() ? url : title,
                url,
                snippet == null ? "" : snippet
            ));
            if (list.size() >= perChannel * 2) {
                break;
            }
        }
        return refineByChannel(list, channelId);
    }

    private List<RealtimeSearchHit> refineByChannel(List<RealtimeSearchHit> hits, String channelId) {
        if ("BROAD".equals(channelId)) {
            return hits.stream().limit(perChannel).toList();
        }
        if ("NOWCODER".equals(channelId)) {
            return hits.stream().filter(h -> isNowcoderUrl(h.url())).limit(perChannel).toList();
        }
        if ("XHS".equals(channelId)) {
            return hits.stream().filter(h -> isXiaoHongShuUrl(h.url())).limit(perChannel).toList();
        }
        return hits.stream()
            .filter(h -> !isNowcoderUrl(h.url()) && !isXiaoHongShuUrl(h.url()))
            .limit(perChannel)
            .toList();
    }

    private static boolean isNowcoderUrl(String url) {
        return containsIgnoreCase(url, "nowcoder.com");
    }

    /** 含短链、CDN 等常见小红书相关域名 */
    private static boolean isXiaoHongShuUrl(String url) {
        if (url == null) {
            return false;
        }
        String u = url.toLowerCase(Locale.ROOT);
        return u.contains("xiaohongshu.com")
            || u.contains("xhslink.com")
            || u.contains("xhscdn.com")
            || u.contains("xhs.cn");
    }

    private void dedupeAcrossSections(List<RealtimeSearchSection> sections) {
        Set<String> seen = new LinkedHashSet<>();
        List<RealtimeSearchSection> rebuilt = new ArrayList<>();
        for (RealtimeSearchSection sec : sections) {
            List<RealtimeSearchHit> kept = new ArrayList<>();
            for (RealtimeSearchHit h : sec.hits()) {
                String key = h.url().trim();
                if (key.isEmpty() || seen.contains(key)) {
                    continue;
                }
                seen.add(key);
                kept.add(h);
            }
            rebuilt.add(new RealtimeSearchSection(sec.channel(), sec.label(), sec.searxQuery(), kept));
        }
        sections.clear();
        sections.addAll(rebuilt);
    }

    private static String normalizeQuery(String raw) {
        if (raw == null) {
            return "";
        }
        String t = raw.trim();
        if (t.length() > 200) {
            t = t.substring(0, 200);
        }
        return t;
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asText(null);
    }

    private static String firstNonBlank(String... parts) {
        if (parts == null) {
            return "";
        }
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                return p;
            }
        }
        return "";
    }

    private static String oneLine(String s, int max) {
        String x = s.replace('\n', ' ').replace('\r', ' ').trim();
        if (x.length() <= max) {
            return x;
        }
        return x.substring(0, max) + "…";
    }

    private static String escapeMd(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\n", " ");
    }

    private static boolean containsIgnoreCase(String hay, String needle) {
        if (hay == null) {
            return false;
        }
        return hay.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }

    private record ChannelSpec(String id, String label, String searxQuery) {
    }
}
