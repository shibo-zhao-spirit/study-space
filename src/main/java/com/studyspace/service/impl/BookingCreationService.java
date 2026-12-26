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
        // 普通查询会固定可重复读的快照，等座位和学生都锁好再查，才能看到排队期间提交的预约。
        Seat seat = seatMapper.selectByIdForUpdate(request.getSeatId());
        if (seat == null) {
            throw new BusinessException(ResultCode.SEAT_NOT_FOUND);
        }
        User user = userMapper.selectByIdForUpdate(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        checkCanBook(user, now);
        if (RoomConstants.SEAT_STATUS_DISABLED.equals(seat.getStatus())) {
            throw new BusinessException(ResultCode.SEAT_DISABLED);
        }

        Room room = roomMapper.selectById(seat.getRoomId());
        if (room == null) {
            throw new BusinessException(ResultCode.ROOM_NOT_FOUND);
        }
        bookingRules.checkBookingTime(room, start, end, now);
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
        // 插入前还没有自增主键。学生行已锁定，同一学生的两笔订单不会同时使用这个临时号。
        booking.setBookingNo("TMP-" + userId);
        booking.setUserId(userId);
        booking.setSeatId(seat.getId());
        booking.setStartTime(start);
        booking.setEndTime(end);
        booking.setStatus(BookingStatus.PENDING_CHECKIN.name());
        booking.setCheckInCode(randomCheckInCode());
        if (bookingMapper.insert(booking) != 1 || booking.getId() == null) {
            throw new BusinessException(ResultCode.SERVER_ERROR, "未取得预约主键，本次预约已撤回");
        }
        String bookingNo = BookingConstants.BOOKING_NO_PREFIX + booking.getId();
        if (bookingMapper.updateBookingNo(booking.getId(), bookingNo) != 1) {
            throw new BusinessException(ResultCode.SERVER_ERROR, "预约编号保存失败，本次预约已撤回");
        }
        booking.setBookingNo(bookingNo);

        log.info("预约成功：bookingNo={}, userId={}, seatId={}, {} - {}",
                booking.getBookingNo(), userId, seat.getId(), fmt(start), fmt(end));

        // 事务回滚时不能发送预约成功通知。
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
