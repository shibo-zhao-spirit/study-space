package com.studyspace.mq;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 消息携带生成通知所需的数据，避免消费时重复查询。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingNotifyMessage {

    /** 消息唯一标识（UUID），消费端用它做幂等：同一条消息重复投递只落一条通知 */
    private String messageId;

    /** 事件类型，存 NotifyEvent 的枚举名，消费端用 NotifyEvent.of() 转回来 */
    private String event;

    /** 接收人 id */
    private Long userId;

    /** 关联的预约 id，纯粹为了排查问题用 */
    private Long bookingId;

    /** 座位展示名，形如「图书馆三楼自习室 A02」 */
    private String seatLabel;

    /** 时段展示，形如「2026-11-26 15:00 - 17:00」 */
    private String timeRange;

    /** 签到码，只有"预约成功"类通知会带，其余为 null */
    private String checkInCode;

    /** 本次扣减的信用分，违约/迟到取消才有值 */
    private Integer deductPoints;

    /** 变动后的信用分，配合 deductPoints 让学生知道现在还剩多少 */
    private Integer creditScore;

    /** 补充说明：取消原因、违约原因、禁约截止时间等 */
    private String remark;

    /** 事件发生时间 */
    private String happenAt;
}
