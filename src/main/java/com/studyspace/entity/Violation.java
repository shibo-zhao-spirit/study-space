package com.studyspace.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 保留已撤销的记录，便于追溯信用变动。 */
@Data
@TableName("violation")
public class Violation {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 违约人 id */
    private Long userId;

    /** 关联预约 id；管理员手动扣分没有对应预约，这里为空 */
    private Long bookingId;

    /** 违约类型，取值见 ViolationType：NO_SHOW / LATE_CANCEL / MANUAL */
    private String type;

    /** 本次扣减的信用分，撤销时按这个值原额返还 */
    private Integer deductScore;

    /** 违约发生时间（不是记录写入时间：手动扣分可能补录昨天的违约） */
    private LocalDateTime happenTime;

    /** 给用户看的违约说明；撤销后会在末尾追加撤销说明 */
    private String reason;

    /** 是否已撤销：0 否 / 1 是 */
    private Integer revoked;

    private LocalDateTime revokeTime;

    /** 操作人（撤销或手动扣分的管理员）id；系统自动判违约时为空 */
    private Long operatorId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
