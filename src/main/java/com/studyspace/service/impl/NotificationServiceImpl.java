package com.studyspace.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.studyspace.constants.CommonConstants;
import com.studyspace.constants.NotifyConstants;
import com.studyspace.dto.PageResult;
import com.studyspace.entity.Notification;
import com.studyspace.enums.NotifyEvent;
import com.studyspace.enums.NotifyType;
import com.studyspace.mapper.NotificationMapper;
import com.studyspace.mq.BookingNotifyMessage;
import com.studyspace.service.NotificationService;
import com.studyspace.vo.NotificationVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private final NotificationMapper notificationMapper;
    private final StringRedisTemplate redis;


    @Override
    public PageResult<NotificationVO> pageMine(Long userId, int page, int size, String type, Boolean unreadOnly) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), CommonConstants.MAX_PAGE_SIZE);
        boolean filterType = StringUtils.hasText(type) && NotifyType.isValid(type);

        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(filterType, Notification::getType, type)
                .eq(Boolean.TRUE.equals(unreadOnly), Notification::getIsRead, NotifyConstants.UNREAD)
                .orderByDesc(Notification::getCreateTime)
                .orderByDesc(Notification::getId);

        Long total = notificationMapper.selectCount(wrapper);
        if (total == null || total == 0) {
            return PageResult.empty(safePage, safeSize);
        }
        wrapper.last("LIMIT " + (long) (safePage - 1) * safeSize + ", " + safeSize);
        List<NotificationVO> list = notificationMapper.selectList(wrapper).stream()
                .map(NotificationVO::from)
                .toList();
        return new PageResult<>(total, safePage, safeSize, list);
    }

    @Override
    public int unreadCount(Long userId) {
        return notificationMapper.countUnread(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markRead(Long notificationId, Long userId) {
        // 限制接收人和未读状态，避免越权或重复刷新已读时间。
        return notificationMapper.markRead(notificationId, userId, LocalDateTime.now()) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int markAllRead(Long userId) {
        return notificationMapper.markAllRead(userId, LocalDateTime.now());
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean handleEvent(BookingNotifyMessage message) {
        if (message == null) {
            log.warn("收到空通知消息，已忽略");
            return false;
        }
        NotifyEvent event = NotifyEvent.of(message.getEvent());
        if (event == null) {
            log.warn("通知事件类型无法识别，已忽略：event={}, messageId={}",
                    message.getEvent(), message.getMessageId());
            return false;
        }
        if (message.getUserId() == null) {
            log.warn("通知缺少接收人，已忽略：event={}, messageId={}", event, message.getMessageId());
            return false;
        }

        String dedupKey = dedupKey(message.getMessageId());
        if (dedupKey != null && !tryMarkConsumed(dedupKey)) {
            log.info("通知消息已处理过，跳过：messageId={}", message.getMessageId());
            return false;
        }

        try {
            Notification notification = new Notification();
            notification.setUserId(message.getUserId());
            notification.setTitle(truncate(event.getTitle(), NotifyConstants.MAX_TITLE_LENGTH));
            notification.setContent(truncate(render(event, message), NotifyConstants.MAX_CONTENT_LENGTH));
            notification.setType(event.getType().name());
            notification.setIsRead(NotifyConstants.UNREAD);
            notificationMapper.insert(notification);

            log.info("通知已入库：id={}, event={}, userId={}, bookingId={}",
                    notification.getId(), event, message.getUserId(), message.getBookingId());
            return true;
        } catch (RuntimeException e) {
            // 写入失败要先撤回去重标记，否则重试的消息也会被拦截。
            releaseConsumed(dedupKey);
            throw e;
        }
    }


    /** 没有 messageId 的老消息无法去重，返回 null 表示不做这一步 */
    private String dedupKey(String messageId) {
        return StringUtils.hasText(messageId) ? NotifyConstants.MESSAGE_KEY_PREFIX + messageId : null;
    }

    /** 只有首次写入去重标记的消费者继续处理。 */
    private boolean tryMarkConsumed(String key) {
        try {
            Boolean first = redis.opsForValue()
                    .setIfAbsent(key, "1", NotifyConstants.MESSAGE_KEY_TTL);
            return !Boolean.FALSE.equals(first);
        } catch (RuntimeException e) {
            // Redis 不可用时继续处理通知，允许出现重复提醒。
            log.warn("通知去重检查失败，按首次消费处理：key={}, 原因={}", key, e.getMessage());
            return true;
        }
    }

    private void releaseConsumed(String key) {
        if (key == null) {
            return;
        }
        try {
            redis.delete(key);
        } catch (RuntimeException e) {
            log.warn("撤销通知去重标记失败（该消息重投时可能被误判为重复）：key={}, 原因={}",
                    key, e.getMessage());
        }
    }


    private String render(NotifyEvent event, BookingNotifyMessage message) {
        String seat = StringUtils.hasText(message.getSeatLabel()) ? message.getSeatLabel() : "座位";
        String time = message.getTimeRange();
        String where = "【" + seat + "】" + (StringUtils.hasText(time) ? "（" + time + "）" : "");
        String code = message.getCheckInCode();
        String remark = message.getRemark();

        List<String> parts = new ArrayList<>();
        switch (event) {
            case BOOKING_CREATED -> {
                parts.add("您已成功预约" + where + "。");
                addSentence(parts, remark);
                if (StringUtils.hasText(code)) {
                    parts.add("签到码 " + code + "。");
                }
                parts.add("请按时到场，超过签到截止时间未签到将记为违约。");
            }
            case BOOKING_REMIND -> {
                parts.add("提醒您：预约的" + where + "即将开始。");
                addSentence(parts, remark);
                if (StringUtils.hasText(code)) {
                    parts.add("签到码 " + code + "。");
                }
                parts.add("请尽快到座位完成签到。");
            }
            case BOOKING_CANCELLED -> {
                parts.add("您的预约" + where + "已取消。");
                if (StringUtils.hasText(remark)) {
                    parts.add("原因：" + remark + "。");
                }
                parts.add(deductText(message.getDeductPoints(), message.getCreditScore()));
            }
            case BOOKING_NO_SHOW -> {
                parts.add("您未在签到窗口内签到，预约" + where + "已记为违约，座位已释放。");
                parts.add(deductText(message.getDeductPoints(), message.getCreditScore()));
                addSentence(parts, remark);
            }
            case BOOKING_COMPLETED -> {
                parts.add("您的预约" + where + "已正常结束，感谢使用。");
                parts.add("请记得带走随身物品。");
            }
            case CREDIT_CHANGED -> {
                parts.add("您的信用分发生变动");
                if (message.getCreditScore() != null) {
                    parts.add("，当前信用分 " + message.getCreditScore() + " 分");
                }
                parts.add("。");
                addSentence(parts, remark);
            }
        }
        return String.join("", parts);
    }

    private void addSentence(List<String> parts, String text) {
        if (StringUtils.hasText(text)) {
            parts.add(text.endsWith("。") ? text : text + "。");
        }
    }

    /** 明确告知是否扣分，避免学生误解。 */
    private String deductText(Integer points, Integer creditScore) {
        if (points == null || points <= 0) {
            return "本次未扣除信用分。";
        }
        StringBuilder sb = new StringBuilder("本次扣除信用分 ").append(points).append(" 分");
        if (creditScore != null) {
            sb.append("，当前信用分 ").append(creditScore).append(" 分");
        }
        return sb.append("。").toString();
    }

    private String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }
}
