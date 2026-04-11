package interview.guide.modules.agent.tools;

import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 聚合 Spring 容器中的 {@link AgentAtomicTool}，供图节点解析调度。
 */
@Component
public class AgentToolRegistry {

    private final Map<String, AgentAtomicTool> byName;

    public AgentToolRegistry(Collection<AgentAtomicTool> tools) {
        this.byName = tools.stream()
            .collect(Collectors.toMap(t -> t.name().toLowerCase(Locale.ROOT), Function.identity(), (a, b) -> a));
    }

    public Optional<AgentAtomicTool> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byName.get(name.trim().toLowerCase(Locale.ROOT)));
    }

    public String describeToolsForPrompt() {
        return byName.values().stream()
            .map(t -> "- " + t.name() + ": " + t.description())
            .sorted()
            .collect(Collectors.joining("\n"));
    }

    /**
     * 生成工具说明时排除若干工具（名称不区分大小写，与 {@link #find} 一致）。
     */
    public String describeToolsForPromptExcluding(Set<String> toolNamesToExclude) {
        if (toolNamesToExclude == null || toolNamesToExclude.isEmpty()) {
            return describeToolsForPrompt();
        }
        Set<String> ex = toolNamesToExclude.stream()
            .filter(n -> n != null && !n.isBlank())
            .map(n -> n.trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
        return byName.entrySet().stream()
            .filter(e -> !ex.contains(e.getKey()))
            .map(e -> "- " + e.getValue().name() + ": " + e.getValue().description())
            .sorted()
            .collect(Collectors.joining("\n"));
    }
}
