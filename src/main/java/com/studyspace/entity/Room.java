package com.studyspace.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@TableName("room")
public class Room {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 自习室名称，同一楼栋下不重复 */
    private String name;

    /** 楼栋，如"图书馆" */
    private String building;

    private Integer floor;

    /** 每日开放时间 */
    private LocalTime openTime;

    /** 每日关闭时间 */
    private LocalTime closeTime;

    /** 座位总数，生成座位后回写 */
    private Integer seatCount;

    /** 状态：OPEN 开放 / CLOSED 关闭 / MAINTENANCE 维护中 */
    private String status;

    private String description;

    /** 逻辑删除保留历史记录。 */
    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
