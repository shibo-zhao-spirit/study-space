package com.studyspace.enums;

import com.studyspace.constants.NotifyConstants;

import java.util.Locale;

/** 同一事件的标题、分类和路由键共用一份定义。 */
public enum NotifyEvent {

    /** 预约创建成功 */
    BOOKING_CREATED("预约成功", NotifyType.BOOKING),
    /** 预约即将开始，提醒去签到 */
    BOOKING_REMIND("即将开始，记得签到", NotifyType.BOOKING),
    /** 预约被取消（学生主动或管理员代取消） */
    BOOKING_CANCELLED("预约已取消", NotifyType.BOOKING),
    /** 预约正常结束 */
    BOOKING_COMPLETED("预约已完成", NotifyType.BOOKING),
    /** 超时未签到，判违约 */
    BOOKING_NO_SHOW("违约提醒", NotifyType.VIOLATION),
    /** 信用分发生变动（扣分、撤销返还、解除禁约） */
    CREDIT_CHANGED("信用分变动", NotifyType.CREDIT);

    /** 通知标题，notification.title 直接用这个值 */
    private final String title;
    /** 通知归类，notification.type 用它的 name() */
    private final NotifyType type;

    NotifyEvent(String title, NotifyType type) {
        this.title = title;
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public NotifyType getType() {
        return type;
    }

    /** 事件名转为点分隔的路由键。 */
    public String routingKey() {
        return NotifyConstants.ROUTING_KEY_PREFIX + name().toLowerCase(Locale.ROOT).replace('_', '.');
    }

    /** 按名称解析事件，便于识别未知消息。 */
    public static NotifyEvent of(String value) {
        if (value == null) {
            return null;
        }
        for (NotifyEvent event : values()) {
            if (event.name().equals(value)) {
                return event;
            }
        }
        return null;
    }
}
