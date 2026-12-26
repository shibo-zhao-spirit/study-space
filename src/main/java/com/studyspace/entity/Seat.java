package com.studyspace.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 行列号用于还原座位布局。 */
@Data
@TableName("seat")
public class Seat {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属自习室 id */
    private Long roomId;

    /** 座位号，如 A01 */
    private String seatNo;

    /** 第几行，从 1 开始 */
    private Integer rowNo;

    /** 第几列，从 1 开始 */
    private Integer colNo;

    /** 座位类型：NORMAL 普通 / WINDOW 靠窗 / POWER 带插座 */
    private String seatType;

    /** 停用看座位状态，实际占用看预约记录。 */
    private String status;

    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
