package com.studyspace.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class UpdateSeatRequest {
    @Pattern(regexp = "NORMAL|WINDOW|POWER", message = "座位类型只能是普通、靠窗或带插座")
    private String seatType;

    @Pattern(regexp = "FREE|DISABLED", message = "座位只能设置为启用或停用")
    private String status;
}
