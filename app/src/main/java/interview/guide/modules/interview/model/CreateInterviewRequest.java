package interview.guide.modules.interview.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建面试会话请求（类而非 record，便于 Jackson 在缺少可选字段时反序列化旧客户端请求）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class CreateInterviewRequest {

    @NotBlank(message = "简历文本不能为空")
    private String resumeText;

    @Min(value = 3, message = "题目数量最少3题")
    @Max(value = 20, message = "题目数量最多20题")
    private int questionCount;

    @NotNull(message = "简历ID不能为空")
    private Long resumeId;

    /** 是否强制创建新会话（忽略未完成的会话），默认为 false */
    private Boolean forceCreate;

    /** 意向公司（可选）；与岗位有内容时将触发联网检索 */
    @Size(max = 120, message = "意向公司名称过长")
    private String targetCompany;

    /** 意向岗位（可选） */
    @Size(max = 120, message = "意向岗位名称过长")
    private String targetPosition;
}
