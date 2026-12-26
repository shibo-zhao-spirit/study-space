package com.studyspace.mq;

import com.studyspace.constants.NotifyConstants;
import com.studyspace.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** 消费异常交给监听容器重试，吞掉异常会让失败消息被确认。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotifyConsumer {

    private final NotificationService notificationService;

    @RabbitListener(queues = NotifyConstants.NOTIFY_QUEUE)
    public void onMessage(BookingNotifyMessage message) {
        log.info("收到通知消息：event={}, userId={}, bookingId={}, messageId={}",
                message.getEvent(), message.getUserId(), message.getBookingId(), message.getMessageId());
        notificationService.handleEvent(message);
    }
}
