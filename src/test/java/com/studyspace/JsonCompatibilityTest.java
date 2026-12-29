package com.studyspace;

import com.studyspace.dto.CreateBookingRequest;
import com.studyspace.mq.BookingNotifyMessage;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class JsonCompatibilityTest extends DatabaseTest {

    @Autowired private ObjectMapper json;
    @Autowired private MessageConverter rabbitMessageConverter;

    @Test
    void acceptsBookingTimeFromWebClient() throws Exception {
        var request = json.readValue("""
                {"seatId":7,"startTime":"2026-11-25 10:00:00","endTime":"2026-11-25 11:00:00"}
                """, CreateBookingRequest.class);
        var start = LocalDateTime.of(2026, 11, 25, 10, 0);
        assertEquals(7L, request.getSeatId());
        assertEquals(start, request.getStartTime());
        assertEquals(start.plusHours(1), request.getEndTime());
    }

    @Test
    void readsQueuedJsonAndPreservesNotificationTypeAndCheckInCode() {
        var properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setHeader("__TypeId__", "com.studyspace.mq.BookingNotifyMessage");
        String body = """
                {"messageId":"test-1","event":"BOOKING_CREATED","userId":9,"checkInCode":"0123","seatLabel":"图书馆 A02"}
                """;
        var message = new Message(body.getBytes(StandardCharsets.UTF_8), properties);
        var event = assertInstanceOf(BookingNotifyMessage.class, rabbitMessageConverter.fromMessage(message));
        assertEquals("0123", event.getCheckInCode());
        assertEquals("图书馆 A02", event.getSeatLabel());
        var outgoing = rabbitMessageConverter.toMessage(event, new MessageProperties());
        assertEquals(BookingNotifyMessage.class.getName(), outgoing.getMessageProperties().getHeader("__TypeId__"));
        assertEquals(event, rabbitMessageConverter.fromMessage(outgoing));
    }
}
