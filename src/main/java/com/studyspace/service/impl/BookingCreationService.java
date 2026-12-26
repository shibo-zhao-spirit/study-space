package com.studyspace.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.constants.BookingConstants;
import com.studyspace.constants.CommonConstants;
import com.studyspace.constants.RoomConstants;
import com.studyspace.constants.UserConstants;
import com.studyspace.dto.CreateBookingRequest;
import com.studyspace.dto.SeatOccupancy;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.enums.BookingStatus;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mapper.UserMapper;
import com.studyspace.mq.NotifyMessages;
import com.studyspace.mq.NotifyProducer;
import com.studyspace.service.BookingRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingCreationService {
    private final BookingMapper bookingMapper;
    private final SeatMapper seatMapper;
    private final RoomMapper roomMapper;
    private final UserMapper userMapper;
    private final NotifyProducer notifyProducer;
    private final BookingRules bookingRules;

    /** 签到窗口：开始前多少分钟开放签到 */
    @Value("${booking.check-in-early-minutes:15}")
    private int checkInEarlyMinutes;
    /** 签到窗口：开始后多少分钟截止签到 */
    @Value("${booking.check-in-late-minutes:15}")
    private int checkInLateMinutes;
    /** 信用分限制线，低于它不能预约 */
    @Value("${booking.credit-limit:60}")
    private int creditLimit;

    @Transactional(rollbackFor = Exception.class)
    public Booking create(Long userId, CreateBookingRequest request) {
        LocalDateTime start = request.getStartTime();
        LocalDateTime end = request.getEndTime();
        // 第 1 条 SQL 就锁座位：同一个座位的第二个请求会在这一行排队，
        // 等第一个人提交后才继续往下走，下面查冲突一定能看到刚插入的那条预约。
        Seat seat = seatMapper.selectByIdForUpdate(request.getSeatId());
        if (seat == null) {
            throw new BusinessException(ResultCode.SEAT_NOT_FOUND);
        }
        if (RoomConstants.SEAT_STATUS_DISABLED.equals(seat.getStatus())) {
            throw new BusinessException(ResultCode.SEAT_DISABLED);
        }

        Room room = roomMapper.selectById(seat.getRoomId());
        if (room == null) {
            throw new BusinessException(ResultCode.ROOM_NOT_FOUND);
        }
        LocalDateTime now = LocalDateTime.now();
        bookingRules.checkBookingTime(room, start, end, now);

        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        checkCanBook(user, now);

        bookingRules.checkDailyLimit(userId, start.toLocalDate());
        checkConflicts(userId, seat.getId(), room, start, end);
        return saveBooking(userId, seat, room, start, end);
    }

    private void checkConflicts(Long userId, Long seatId, Room room, LocalDateTime start, LocalDateTime end) {
        if (bookingMapper.countSeatOverlap(seatId, start, end) > 0) {
            throw new BusinessException(ResultCode.SEAT_ALREADY_BOOKED,
                    "该座位 " + fmt(start) + " - " + fmt(end) + " 已被预约。" + freeSeatHint(room, start, end));
        }
        if (bookingMapper.countUserOverlap(userId, start, end) > 0) {
            throw new BusinessException(ResultCode.BOOKING_TIME_CONFLICT);
        }
    }

    private Booking saveBooking(Long userId, Seat seat, Room room, LocalDateTime start, LocalDateTime end) {
        Booking booking = new Booking();
        booking.setBookingNo(nextBookingNo());
        booking.setUserId(userId);
        booking.setSeatId(seat.getId());
        booking.setStartTime(start);
        booking.setEndTime(end);
        booking.setStatus(BookingStatus.PENDING_CHECKIN.name());
        booking.setCheckInCode(randomCheckInCode());
        bookingMapper.insert(booking);

        log.info("预约成功：bookingNo={}, userId={}, seatId={}, {} - {}",
                booking.getBookingNo(), userId, seat.getId(), fmt(start), fmt(end));

        // 预约成功通知：publishAfterCommit 只是把消息"挂"在事务上，等事务提交才真正投递。
        // 如果后面任何一步失败导致回滚，这条通知不会发出去；
        // 如果 RabbitMQ 正好挂了，这里也只会记日志，不会把已经成功的预约变成失败。
        notifyProducer.publishAfterCommit(NotifyMessages.created(
                booking, seat, room,
                start.minusMinutes(checkInEarlyMinutes),
                start.plusMinutes(checkInLateMinutes)));

        return booking;
    }

    /** 信用分 / 禁用 / 禁约期校验 */
    private void checkCanBook(User user, LocalDateTime now) {
        if (user.getStatus() != null && user.getStatus() != UserConstants.STATUS_NORMAL) {
            throw new BusinessException(ResultCode.ACCOUNT_DISABLED);
        }
        int score = creditOf(user);
        if (user.getBanUntil() != null && user.getBanUntil().isAfter(now)) {
            throw new BusinessException(ResultCode.CREDIT_NOT_ENOUGH,
                    "信用分 " + score + " 分，处于限制预约期，将于 " + fmt(user.getBanUntil()) + " 自动恢复");
        }
        if (score < creditLimit) {
            throw new BusinessException(ResultCode.CREDIT_NOT_ENOUGH,
                    "信用分 " + score + " 分，低于 " + creditLimit + " 分，暂时不能预约");
        }
    }

    /**
     * 座位冲突时给一句"换哪个座位"的提示（需求第 3 章第 4 步）
     * <p>最多列 3 个同房间、同时段空闲的座位号；一个都没有就提醒换时间。</p>
     */
    private String freeSeatHint(Room room, LocalDateTime start, LocalDateTime end) {
        List<Seat> seats = seatMapper.selectList(new LambdaQueryWrapper<Seat>()
                .eq(Seat::getRoomId, room.getId())
                .ne(Seat::getStatus, RoomConstants.SEAT_STATUS_DISABLED)
                .orderByAsc(Seat::getRowNo)
                .orderByAsc(Seat::getColNo));
        Set<Long> occupied = bookingMapper.selectOccupancy(room.getId(), start, end).stream()
                .map(SeatOccupancy::getSeatId)
                .collect(Collectors.toSet());
        String free = seats.stream()
                .filter(seat -> !occupied.contains(seat.getId()))
                .limit(3)
                .map(Seat::getSeatNo)
                .collect(Collectors.joining("、"));
        return free.isEmpty() ? "该时段本自习室已无空位，请换个时间" : "同房间还有空位：" + free + "，可以换一个";
    }

    /**
     * 预约编号：BK + 秒级时间戳 + 2 位随机数
     * <p>不用"当天第几单"的序号，是因为两个不同座位同时下单时都会算到同一个序号，
     * 撞了唯一索引就只能让用户重试；时间戳 + 随机数在实际并发量下不会重复。</p>
     */
    private String nextBookingNo() {
        return BookingConstants.BOOKING_NO_PREFIX + BookingConstants.BOOKING_NO_TIME_FORMATTER.format(LocalDateTime.now())
                + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
    }

    private String randomCheckInCode() {
        return String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    private int creditOf(User user) {
        return user.getCreditScore() == null ? UserConstants.DEFAULT_CREDIT_SCORE : user.getCreditScore();
    }

    private String fmt(LocalDateTime time) {
        return time == null ? null : CommonConstants.DATE_TIME_FORMATTER.format(time);
    }
}
