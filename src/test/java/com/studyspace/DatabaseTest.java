package com.studyspace;

import com.studyspace.task.BookingRemindTask;
import com.studyspace.task.CheckInScheduledTask;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:mysql://127.0.0.1:3306/study_space_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
        "spring.data.redis.database=15",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "logging.level.com.studyspace.mapper=warn"
})
abstract class DatabaseTest {
    // 阻止测试消息进入业务队列，保留真实事务提交后的发送动作供断言。
    @MockitoBean protected RabbitTemplate rabbitTemplate;
    @MockitoBean private BookingRemindTask bookingRemindTask;
    @MockitoBean private CheckInScheduledTask checkInScheduledTask;
}
