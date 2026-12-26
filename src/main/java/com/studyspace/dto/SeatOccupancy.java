package com.studyspace.dto;

import lombok.Data;

@Data
public class SeatOccupancy {

    private Long seatId;

    /** 预约状态：PENDING_CHECKIN 待签到 / CHECKED_IN 使用中 */
    private String status;
}
