package interview.guide.modules.agent.dto;

import java.util.List;

/**
 * 联网实时检索 API 返回结构（按渠道分组）。
 */
public final class RealtimeSearchDtos {

    private RealtimeSearchDtos() {
    }

    public record RealtimeSearchResponse(
        String query,
        boolean searchEnabled,
        boolean searxConfigured,
        /** 后端能否访问到 SearXNG 根地址（例如首页 HTTP 2xx/3xx），用于区分「未连上」与「连上但搜索引擎无结果」。 */
        boolean searxReachable,
        String message,
        List<RealtimeSearchSection> sections,
        List<RealtimeSearchHit> fallbackLinks
    ) {
    }

    public record RealtimeSearchSection(
        String channel,
        String label,
        String searxQuery,
        List<RealtimeSearchHit> hits
    ) {
    }

    public record RealtimeSearchHit(
        String title,
        String url,
        String snippet
    ) {
    }
}
