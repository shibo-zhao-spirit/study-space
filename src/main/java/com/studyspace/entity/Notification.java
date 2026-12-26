package com.studyspace.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 通知由消息消费者写入，业务操作无需等待入库。 */
@Data
@TableName("notification")
public class Notification {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 接收人 id，查询时永远按它过滤，学生看不到别人的通知 */
    private Long userId;

    /** 标题，由 NotifyEvent 决定，不超过 100 字 */
    private String title;

    /** 正文，由消息内容拼成，不超过 500 字（超出会截断） */
    private String content;

    /** 分类：BOOKING / VIOLATION / CREDIT / SYSTEM，见 NotifyType */
    private String type;

    /** 是否已读：0 未读 / 1 已读 */
    private Integer isRead;

    /** 阅读时间，未读时为 null */
    private LocalDateTime readTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
