package com.studyspace.mq;

import com.studyspace.constants.NotifyConstants;
import com.studyspace.enums.NotifyEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 投递失败只记录日志，避免已提交的业务被误报为失败。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotifyProducer {

    private final RabbitTemplate rabbitTemplate;

    /** 事务提交后再投递，避免回滚后仍发出成功通知。没有事务时立即发送。 */
    public void publishAfterCommit(BookingNotifyMessage message) {
        if (message == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish(message);
                }
            });
            return;
        }
        publish(message);
    }

    public void publish(BookingNotifyMessage message) {
        NotifyEvent event = NotifyEvent.of(message.getEvent());
        if (event == null) {
            log.warn("未知的通知事件，跳过投递：event={}", message.getEvent());
            return;
        }
        try {
            rabbitTemplate.convertAndSend(NotifyConstants.NOTIFY_EXCHANGE, event.routingKey(), message);
            log.info("通知已投递：event={}, userId={}, bookingId={}, messageId={}",
                    event, message.getUserId(), message.getBookingId(), message.getMessageId());
        } catch (Exception e) {
            log.error("通知投递失败，业务流程不受影响：event={}, userId={}, 原因={}",
                    event, message.getUserId(), e.getMessage());
        }
    }
}
