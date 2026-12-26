package com.studyspace.vo;

import lombok.Data;

import java.util.List;

/** 前端按最大行列号绘制布局，缺少座位的位置留空。 */
@Data
public class SeatLayoutVO {

    private Long roomId;
    private String roomName;
    /** 最大行号 */
    private Integer rowCount;
    /** 最大列号 */
    private Integer colCount;
    /** 座位总数 */
    private Integer seatCount;
    private List<SeatVO> seats;
}
