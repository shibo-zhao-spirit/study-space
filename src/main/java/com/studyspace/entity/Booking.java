package com.studyspace.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("booking")
public class Booking {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 展示编号取自预约主键，旧编号保留。 */
    private String bookingNo;

    /** 预约人 id，取自登录令牌，不接受前端传值 */
    private Long userId;

    private Long seatId;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    /** 状态：见 BookingStatus 枚举 */
    private String status;

    /** 签到码，4 位数字 */
    private String checkInCode;

    /** 实际签到时间 */
    private LocalDateTime checkInTime;

    /** 实际签退时间 */
    private LocalDateTime checkOutTime;

    private String cancelReason;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
