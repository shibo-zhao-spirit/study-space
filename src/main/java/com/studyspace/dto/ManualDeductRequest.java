package com.studyspace.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ManualDeductRequest {

    /** 被扣分的学生 id（管理员自己不能给自己扣分，service 里会校验角色） */
    @NotNull(message = "违约人不能为空")
    private Long userId;

    /** 下限由注解校验，上限取自业务配置。 */
    @NotNull(message = "扣分不能为空")
    @Min(value = 1, message = "扣分至少 1 分")
    private Integer points;

    /** 扣分原因，会原样展示给学生，必须写清楚 */
    @NotBlank(message = "扣分原因不能为空")
    @Size(max = 255, message = "扣分原因最多 255 个字")
    private String reason;

    /** 未指定发生时间时按当前时间记录。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime happenTime;
}
