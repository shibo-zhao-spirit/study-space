package com.studyspace.task;

import com.studyspace.constants.NotifyConstants;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mq.NotifyMessages;
import com.studyspace.mq.NotifyProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 按预约编号记录提醒，防止重复扫描时再次发送。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingRemindTask {

    private final BookingMapper bookingMapper;
    private final SeatMapper seatMapper;
    private final RoomMapper roomMapper;
    private final NotifyProducer notifyProducer;
    private final StringRedisTemplate redis;

    /** 提前多少分钟提醒 */
    @Value("${notify.remind-minutes:15}")
    private int remindMinutes;
    /** 签到窗口起点：开始前多少分钟（提醒文案里要告诉学生几点能签） */
    @Value("${booking.check-in-early-minutes:15}")
    private int checkInEarlyMinutes;
    /** 签到窗口终点：开始后多少分钟 */
    @Value("${booking.check-in-late-minutes:15}")
    private int checkInLateMinutes;

    @Scheduled(cron = "0 * * * * ?")
    public void remindUpcoming() {
        // 从整分钟开始查询，避免任务执行时的毫秒偏差漏掉整点预约。
        LocalDateTime from = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).plusMinutes(remindMinutes);
        LocalDateTime to = from.plusMinutes(1);

        List<Booking> upcoming = bookingMapper.selectUpcoming(from, to);
        if (upcoming.isEmpty()) {
            return;
        }
        log.info("定时任务：发现 {} 条即将开始的预约，准备投递签到提醒", upcoming.size());

        // 批量查询座位和自习室，避免逐单查库。
        Set<Long> seatIds = upcoming.stream().map(Booking::getSeatId).collect(Collectors.toSet());
        Map<Long, Seat> seatMap = seatIds.isEmpty() ? Map.of()
                : seatMapper.selectBatchIds(seatIds).stream().collect(Collectors.toMap(Seat::getId, s -> s));
        Set<Long> roomIds = seatMap.values().stream().map(Seat::getRoomId).collect(Collectors.toSet());
        Map<Long, Room> roomMap = roomIds.isEmpty() ? Map.of()
                : roomMapper.selectBatchIds(roomIds).stream().collect(Collectors.toMap(Room::getId, r -> r));

        for (Booking booking : upcoming) {
            if (!markReminded(booking.getId())) {
                log.info("该预约已提醒过，跳过：bookingId={}", booking.getId());
                continue;
            }
            Seat seat = seatMap.get(booking.getSeatId());
            Room room = seat == null ? null : roomMap.get(seat.getRoomId());
            try {
                notifyProducer.publish(NotifyMessages.remind(
                        booking, seat, room,
                        booking.getStartTime().minusMinutes(checkInEarlyMinutes),
                        booking.getStartTime().plusMinutes(checkInLateMinutes)));
            } catch (Exception e) {
                // 单条投递失败不应中断整轮提醒。
                log.error("投递签到提醒失败：bookingId={}", booking.getId(), e);
            }
        }
    }

    private boolean markReminded(Long bookingId) {
        try {
            Boolean first = redis.opsForValue().setIfAbsent(
                    NotifyConstants.REMIND_KEY_PREFIX + bookingId, "1", NotifyConstants.REMIND_KEY_TTL);
            return !Boolean.FALSE.equals(first);
        } catch (RuntimeException e) {
            // Redis 不可用时继续提醒，避免整批漏发。
            log.warn("提醒标记写入失败，按未提醒处理：bookingId={}, 原因={}", bookingId, e.getMessage());
            return true;
        }
    }
}
