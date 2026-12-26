package com.studyspace.service;

import com.studyspace.dto.PageResult;
import com.studyspace.mq.BookingNotifyMessage;
import com.studyspace.vo.NotificationVO;

public interface NotificationService {

    /** 我的通知列表，可按分类筛选、只看未读 */
    PageResult<NotificationVO> pageMine(Long userId, int page, int size, String type, Boolean unreadOnly);

    /** 未读条数，前端消息中心的小红点 */
    int unreadCount(Long userId);

    /** 单条标记已读，返回 false 表示这条不是你的、或本来就已读 */
    boolean markRead(Long notificationId, Long userId);

    /** 全部标记已读，返回本次真正由未读变已读的条数 */
    int markAllRead(Long userId);

    /** 消息已处理或无效时返回 false。 */
    boolean handleEvent(BookingNotifyMessage message);
}
