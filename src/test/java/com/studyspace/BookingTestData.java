package com.studyspace;

import com.studyspace.dto.CreateBookingRequest;
import com.studyspace.dto.RoomRequest;
import com.studyspace.dto.UpdateSeatRequest;
import com.studyspace.constants.NotifyConstants;
import com.studyspace.enums.NotifyEvent;
import com.studyspace.mq.BookingNotifyMessage;
import com.studyspace.service.NotificationService;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mapper.UserMapper;
import com.studyspace.service.BookingService;
import com.studyspace.service.RoomService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

abstract class BookingTestData extends DatabaseTest {
    @Autowired protected BookingService bookingService;
    @Autowired protected RoomService roomService;
    @Autowired protected BookingMapper bookingMapper;
    @Autowired protected RoomMapper roomMapper;
    @Autowired protected SeatMapper seatMapper;
    @Autowired protected UserMapper userMapper;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected NotificationService notificationService;
    @Autowired protected StringRedisTemplate redis;
    private final List<String> notificationKeys = new ArrayList<>();

    protected final String suffix = UUID.randomUUID().toString().substring(0, 12);
    protected final List<Long> userIds = new ArrayList<>();
    protected final List<Long> seatIds = new ArrayList<>();
    protected final LocalDateTime start = LocalDate.now().plusDays(1).atTime(9, 0);
    protected Long roomId;
    protected Long seatId;
    protected Long userId;

    @BeforeEach
    void createFixture() {
        // 任何测试数据写入前先确认连接的是独立测试库。
        if (!"study_space_test".equals(jdbc.queryForObject("SELECT DATABASE()", String.class))) {
            throw new IllegalStateException("预约测试只允许使用 study_space_test");
        }
        Room room = new Room();
        room.setName("预约测试-" + suffix);
        room.setBuilding("测试楼");
        room.setFloor(1);
        room.setOpenTime(LocalTime.of(7, 0));
        room.setCloseTime(LocalTime.of(23, 0));
        room.setSeatCount(1);
        room.setStatus("OPEN");
        roomMapper.insert(room);
        roomId = room.getId();
        seatId = addSeat();
        userId = addStudent();
    }

    protected Long addSeat() {
        Seat seat = new Seat();
        seat.setRoomId(roomId);
        seat.setSeatNo(String.format("A%02d", seatIds.size() + 1));
        seat.setRowNo(1);
        seat.setColNo(seatIds.size() + 1);
        seat.setSeatType("NORMAL");
        seat.setStatus("FREE");
        seatMapper.insert(seat);
        seatIds.add(seat.getId());
        return seat.getId();
    }

    protected Long addStudent() {
        User user = new User();
        user.setStudentNo("TEST" + suffix + userIds.size());
        user.setPassword("test-only");
        user.setNickname("测试学生" + suffix + userIds.size());
        user.setRole("STUDENT");
        user.setCreditScore(100);
        user.setStatus(1);
        userMapper.insert(user);
        userIds.add(user.getId());
        return user.getId();
    }

    protected Long addAdmin() {
        Long adminId = addStudent();
        jdbc.update("UPDATE user SET role = 'ADMIN' WHERE id = ?", adminId);
        return adminId;
    }

    protected RoomRequest roomChange(String status, int openHour, int closeHour) {
        RoomRequest change = new RoomRequest();
        change.setName("预约测试-" + suffix);
        change.setBuilding("测试楼");
        change.setFloor(1);
        change.setStatus(status);
        change.setOpenTime(LocalTime.of(openHour, 0));
        change.setCloseTime(LocalTime.of(closeHour, 0));
        return change;
    }

    protected UpdateSeatRequest seatChange(String type, String status) {
        UpdateSeatRequest change = new UpdateSeatRequest();
        change.setSeatType(type);
        change.setStatus(status);
        return change;
    }

    protected CreateBookingRequest request(Long seat, LocalDateTime from, LocalDateTime to) {
        CreateBookingRequest request = new CreateBookingRequest();
        request.setSeatId(seat);
        request.setStartTime(from);
        request.setEndTime(to);
        return request;
    }

    protected Booking insertBooking(Long student, Long seat, LocalDateTime from, LocalDateTime to, String status) {
        Booking booking = new Booking();
        booking.setBookingNo(UUID.randomUUID().toString().replace("-", ""));
        booking.setSeatId(seat);
        booking.setUserId(student);
        booking.setStartTime(from);
        booking.setEndTime(to);
        booking.setStatus(status);
        booking.setCheckInCode("1234");
        bookingMapper.insert(booking);
        return booking;
    }

    protected BookingNotifyMessage singleMessage(NotifyEvent event) {
        ArgumentCaptor<BookingNotifyMessage> sent = ArgumentCaptor.forClass(BookingNotifyMessage.class);
        verify(rabbitTemplate).convertAndSend(eq(NotifyConstants.NOTIFY_EXCHANGE), eq(event.routingKey()), sent.capture());
        BookingNotifyMessage message = sent.getValue();
        notificationKeys.add(NotifyConstants.MESSAGE_KEY_PREFIX + message.getMessageId());
        return message;
    }

    @AfterEach
    void cleanFixture() {
        if (roomId == null) return;
        for (Long id : userIds) {
            jdbc.update("DELETE FROM notification WHERE user_id = ?", id);
            jdbc.update("DELETE FROM violation WHERE user_id = ?", id);
            jdbc.update("DELETE FROM booking WHERE user_id = ?", id);
            jdbc.update("DELETE FROM user WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM seat WHERE room_id = ?", roomId);
        jdbc.update("DELETE FROM room WHERE id = ?", roomId);
        if (!notificationKeys.isEmpty()) redis.delete(notificationKeys);
    }
}
