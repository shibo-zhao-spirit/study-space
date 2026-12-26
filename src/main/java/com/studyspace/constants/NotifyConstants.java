package com.studyspace.constants;

import java.time.Duration;

/** 声明队列和投递消息共用名称，避免两端不一致。 */
public final class NotifyConstants {

    private NotifyConstants() {
    }


    /** 通知交换机：topic 类型，按路由键把消息分发到不同队列 */
    public static final String NOTIFY_EXCHANGE = "study.notify.exchange";

    /** 通知主队列：消费者真正监听的就是它 */
    public static final String NOTIFY_QUEUE = "study.notify.queue";

    /** 死信交换机：消费失败重试用尽的消息转到这里，不会被直接丢弃 */
    public static final String NOTIFY_DLX = "study.notify.dlx";

    /** 死信队列：没有消费者，只用来留存和排查，管理台里能看到堆积了多少条 */
    public static final String NOTIFY_DLQ = "study.notify.dlq";


    /** 路由键由事件名和统一前缀拼成。 */
    public static final String ROUTING_KEY_PREFIX = "notify.";

    /** 主队列的绑定规则：notify.# 匹配 notify 开头的所有键，新增事件类型不用再改绑定 */
    public static final String ROUTING_BINDING = "notify.#";

    /** 死信队列绑定键 */
    public static final String ROUTING_DLQ = "notify.dead";


    /** notification.title varchar(100) */
    public static final int MAX_TITLE_LENGTH = 100;

    /** notification.content varchar(500) */
    public static final int MAX_CONTENT_LENGTH = 500;

    /** 未读 */
    public static final int UNREAD = 0;

    /** 已读 */
    public static final int READ = 1;


    /** 按预约编号去重，避免重复扫描多次提醒。 */
    public static final String REMIND_KEY_PREFIX = "notify:remind:";

    public static final Duration REMIND_KEY_TTL = Duration.ofDays(1);

    /** 按消息编号去重，避免重复投递生成多条通知。 */
    public static final String MESSAGE_KEY_PREFIX = "notify:message:";

    public static final Duration MESSAGE_KEY_TTL = Duration.ofDays(3);

    /** 默认在签到窗口开放时提醒。 */
    public static final int DEFAULT_REMIND_MINUTES = 15;
}
