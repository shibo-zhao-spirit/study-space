package com.studyspace.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户编号从登录令牌获取，避免冒用他人身份。 */
@Data
public class CreateBookingRequest {

    @NotNull(message = "座位不能为空")
    private Long seatId;

    /** 时间格式统一为 2026-11-25 10:00:00 */
    @NotNull(message = "开始时间不能为空")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    @NotNull(message = "结束时间不能为空")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
}
