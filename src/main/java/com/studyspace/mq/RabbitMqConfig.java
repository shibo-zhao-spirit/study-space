package com.studyspace.mq;

import com.studyspace.constants.NotifyConstants;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/** 连接与监听容器由 Spring Boot 配置，这里声明通知队列、绑定和消息转换器。 */
@Configuration
public class RabbitMqConfig {


    @Bean
    public TopicExchange notifyExchange() {
        return new TopicExchange(NotifyConstants.NOTIFY_EXCHANGE, true, false);
    }

    /** 重试用尽后拒绝重新入队，消息转入死信队列供排查。 */
    @Bean
    public Queue notifyQueue() {
        return QueueBuilder.durable(NotifyConstants.NOTIFY_QUEUE)
                .deadLetterExchange(NotifyConstants.NOTIFY_DLX)
                .deadLetterRoutingKey(NotifyConstants.ROUTING_DLQ)
                .build();
    }

    /** 死信交换机：用 direct 就够了，失败消息只有一个去处 */
    @Bean
    public DirectExchange notifyDlx() {
        return new DirectExchange(NotifyConstants.NOTIFY_DLX, true, false);
    }

    /** 死信队列：故意不写消费者，消息停在这里等人工排查 */
    @Bean
    public Queue notifyDlq() {
        return QueueBuilder.durable(NotifyConstants.NOTIFY_DLQ).build();
    }

    /** 主队列绑定：notify.# 一次覆盖所有 notify 开头的事件键 */
    @Bean
    public Binding notifyBinding(Queue notifyQueue, TopicExchange notifyExchange) {
        return BindingBuilder.bind(notifyQueue).to(notifyExchange).with(NotifyConstants.ROUTING_BINDING);
    }

    /** 死信队列绑定到死信交换机 */
    @Bean
    public Binding notifyDlqBinding(Queue notifyDlq, DirectExchange notifyDlx) {
        return BindingBuilder.bind(notifyDlq).to(notifyDlx).with(NotifyConstants.ROUTING_DLQ);
    }


    /** 发送端和监听端共用 JSON 转换器。 */
    @Bean
    public MessageConverter rabbitMessageConverter() {
        // 旧队列用消息类全名作为 __TypeId__，只映射本系统的通知类型。
        var types = new DefaultJacksonJavaTypeMapper();
        types.setIdClassMapping(Map.of(BookingNotifyMessage.class.getName(), BookingNotifyMessage.class));
        var converter = new JacksonJsonMessageConverter();
        converter.setJavaTypeMapper(types);
        return converter;
    }
}
