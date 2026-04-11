package interview.guide.modules.agent;

import interview.guide.common.result.Result;
import interview.guide.modules.agent.dto.RealtimeSearchDtos.RealtimeSearchResponse;
import interview.guide.modules.agent.search.MultiSourceWebSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 前端「实时检索」：聚合官网招聘、牛客、小红书等方向的公开网页摘要。
 */
@RestController
@RequiredArgsConstructor
public class RealtimeSearchController {

    private final MultiSourceWebSearchService multiSourceWebSearchService;

    @GetMapping("/api/realtime-search")
    public Result<RealtimeSearchResponse> realtimeSearch(@RequestParam("q") String q) {
        return Result.success(multiSourceWebSearchService.searchGrouped(q));
    }
}
