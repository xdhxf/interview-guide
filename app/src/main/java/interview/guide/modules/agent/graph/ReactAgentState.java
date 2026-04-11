package interview.guide.modules.agent.graph;

import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;
import org.bsc.langgraph4j.state.Reducer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * LangGraph4j 共享状态：承载 ReAct 轨迹、路由键与工具入参。
 */
public class ReactAgentState extends AgentState {

    public static final String SCRATCHPAD = "scratchpad";
    public static final String USER_TASK = "user_task";
    public static final String KB_IDS_JSON = "kb_ids_json";
    public static final String ROUTE_AFTER_THINK = "route_after_think";
    public static final String ROUTE_AFTER_EVAL = "route_after_eval";
    public static final String PENDING_TOOL_NAME = "pending_tool_name";
    public static final String PENDING_TOOL_INPUT = "pending_tool_input";
    public static final String LAST_OBSERVATION = "last_observation";
    public static final String ITERATION = "iteration";
    public static final String FINAL_ANSWER = "final_answer";

    public static final String EDGE_TOOL = "tool";
    public static final String EDGE_FINISH = "finish";
    public static final String EDGE_REPEAT = "repeat";
    public static final String EDGE_FINALIZE = "finalize";

    private static final Reducer<String> REPLACE = (old, val) -> val != null ? val : old;
    private static final Reducer<Integer> REPLACE_INT = (old, val) -> val != null ? val : old;

    public static final Map<String, Channel<?>> SCHEMA = Map.of(
        SCRATCHPAD, Channels.appender(ArrayList::new),
        USER_TASK, Channels.base(REPLACE, () -> ""),
        KB_IDS_JSON, Channels.base(REPLACE, () -> ""),
        ROUTE_AFTER_THINK, Channels.base(REPLACE, () -> EDGE_FINISH),
        ROUTE_AFTER_EVAL, Channels.base(REPLACE, () -> EDGE_FINALIZE),
        PENDING_TOOL_NAME, Channels.base(REPLACE, () -> ""),
        PENDING_TOOL_INPUT, Channels.base(REPLACE, () -> ""),
        LAST_OBSERVATION, Channels.base(REPLACE, () -> ""),
        ITERATION, Channels.base(REPLACE_INT, () -> 0),
        FINAL_ANSWER, Channels.base(REPLACE, () -> "")
    );

    public ReactAgentState(Map<String, Object> initData) {
        super(initData);
    }

    @SuppressWarnings("unchecked")
    public List<String> scratchpad() {
        return value(SCRATCHPAD)
            .map(v -> (List<String>) v)
            .orElseGet(List::of);
    }

    public String userTask() {
        return value(USER_TASK).map(Object::toString).orElse("");
    }

    public int iteration() {
        return value(ITERATION).map(v -> (Integer) v).orElse(0);
    }

    public Optional<String> routeAfterThink() {
        return value(ROUTE_AFTER_THINK).map(Object::toString);
    }

    public Optional<String> routeAfterEval() {
        return value(ROUTE_AFTER_EVAL).map(Object::toString);
    }

    public static Map<String, Object> initialData(String userTask, List<Long> knowledgeBaseIds) {
        Map<String, Object> m = new HashMap<>();
        m.put(USER_TASK, userTask == null ? "" : userTask);
        m.put(KB_IDS_JSON, encodeKbIds(knowledgeBaseIds));
        m.put(ITERATION, 0);
        m.put(ROUTE_AFTER_THINK, EDGE_FINISH);
        m.put(ROUTE_AFTER_EVAL, EDGE_FINALIZE);
        return m;
    }

    public static String encodeKbIds(List<Long> knowledgeBaseIds) {
        if (knowledgeBaseIds == null || knowledgeBaseIds.isEmpty()) {
            return "";
        }
        return knowledgeBaseIds.stream()
            .filter(Objects::nonNull)
            .map(String::valueOf)
            .collect(Collectors.joining(","));
    }

    public static List<Long> parseKbIds(String jsonOrCsv) {
        if (jsonOrCsv == null || jsonOrCsv.isBlank()) {
            return List.of();
        }
        String[] parts = jsonOrCsv.split(",");
        List<Long> out = new ArrayList<>();
        for (String p : parts) {
            String t = p.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                out.add(Long.parseLong(t));
            } catch (NumberFormatException ignored) {
                // skip invalid token
            }
        }
        return out;
    }
}
