package interview.guide.modules.interview.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 对会话中某一题的作答进行即时评估（可选绑定知识库以增强话术与知识点判断）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class EvaluateInterviewAnswerRequest {

    @NotNull(message = "问题索引不能为空")
    @Min(value = 0, message = "问题索引无效")
    private Integer questionIndex;

    /** 可选：覆盖会话中已保存的答案（用于刚提交尚未落库等场景，一般不需要） */
    private String answerOverride;

    /** 可选：用于 RAG 检索的知识库 ID；不传则不做向量检索，仅模型评估 */
    private List<Long> knowledgeBaseIds;
}
