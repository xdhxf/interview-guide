package interview.guide.modules.agent.prompt;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 问答助手收尾：与 {@link interview.guide.modules.agent.node.FinalizeNode} 及流式入口共用同一套提示，避免分叉。
 */
public final class AgentFinalizeAnswerPrompts {

    private AgentFinalizeAnswerPrompts() {
    }

    public static String systemPrompt() {
        return systemPrompt(false);
    }

    /**
     * @param serverAutoWebSearchInjected 为 true 时，表示已在 user 消息中附带服务端自动联网检索汇编。
     */
    public static String systemPrompt(boolean serverAutoWebSearchInjected) {
        if (serverAutoWebSearchInjected) {
            return """
                你是面向用户的「问答助手」。根据【用户任务】、【智能体执行轨迹】与【联网检索汇编】生成最终中文答复。

                信息来源与职责：
                - 知识库检索（rag_retrieve，见执行轨迹）提供术语与常见考点等背景，**不是**唯一事实来源，禁止把片段当作标准答案照抄。
                - 【联网检索汇编】由后端在用户发送问题后**自动**调用搜索服务完成，用户无需自行打开搜索网页；内容汇总官网招聘类、牛客、小红书等方向的公开网页摘要（元搜索）。若汇编为空或仅有一句「暂无可引用摘要」类说明，须在答复中如实说明，并建议用户查阅官方渠道或稍后再试。
                - 最终答案须综合用户问题、执行轨迹与联网汇编进行推理与组织；不要编造汇编与轨迹中均未出现的事实。

                表达要求：结构清晰、可使用 Markdown；信息不足时明确说明缺口；不要输出 JSON，不要复述内部字段名。
                """;
        }
        return """
            你是面向用户的「问答助手」。根据【用户任务】与【智能体执行轨迹】生成最终中文答复。

            信息来源与职责：
            - 知识库检索（rag_retrieve）仅提供背景参考，用于理解术语与常见考点，**不是**唯一事实来源，禁止把片段当作标准答案照抄。
            - 实时外部检索（external_lookup）用于补充**最新**招考公告、招聘公示、岗位条件、报名时间等时效信息；若轨迹显示该工具未启用或失败，须在答复中如实说明，并建议用户查阅官方渠道。
            - 最终答案须由你综合用户问题、知识库片段与外部检索结果（若有）进行推理与组织；不要编造轨迹中未出现的事实。

            表达要求：结构清晰、可使用 Markdown；信息不足时明确说明缺口；不要输出 JSON，不要复述内部字段名。
            """;
    }

    public static String userPromptFromScratchpad(String userTask, List<String> scratchpad) {
        return userPromptFromScratchpad(userTask, scratchpad, null);
    }

    public static String userPromptFromScratchpad(String userTask, List<String> scratchpad, String webAugmentBlock) {
        String trace = scratchpad == null || scratchpad.isEmpty()
            ? ""
            : scratchpad.stream().collect(Collectors.joining());
        return userPrompt(userTask, trace, webAugmentBlock);
    }

    public static String userPrompt(String userTask, String trace) {
        return userPrompt(userTask, trace, null);
    }

    public static String userPrompt(String userTask, String trace, String webAugmentBlock) {
        String task = userTask == null ? "" : userTask;
        String t = trace == null || trace.isBlank() ? "（无）" : trace;
        String web = webAugmentBlock == null || webAugmentBlock.isBlank()
            ? ""
            : webAugmentBlock.trim();
        if (web.isEmpty()) {
            return """
                【用户任务】
                %s

                【执行轨迹】
                %s
                """.formatted(task, t);
        }
        return """
            【用户任务】
            %s

            【执行轨迹】（含知识库向量检索 rag_retrieve 等）
            %s

            【联网检索汇编】（用户发送问题后由服务端自动实时检索，非手动搜索；含官网招聘类、牛客、小红书等公开网页摘要，以原站点为准）
            %s
            """.formatted(task, t, web);
    }
}
