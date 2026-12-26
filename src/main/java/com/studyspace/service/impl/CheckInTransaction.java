package com.studyspace.service.impl;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.constants.CommonConstants;
import com.studyspace.constants.RoomConstants;
import com.studyspace.constants.UserConstants;
import com.studyspace.vo.BookingVO;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.enums.BookingStatus;
import com.studyspace.mapper.CheckInMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mapper.UserMapper;
import com.studyspace.mq.NotifyMessages;
import com.studyspace.mq.NotifyProducer;
import com.studyspace.service.BookingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CheckInTransaction {
    private final CheckInMapper checkInMapper;
    private final SeatMapper seatMapper;
    private final RoomMapper roomMapper;
    private final UserMapper userMapper;
    private final BookingService bookingService;
    private final NotifyProducer notifyProducer;

    @Value("${booking.check-in-early-minutes}")
    private int checkInEarlyMinutes;
    @Value("${booking.check-in-late-minutes}")
    private int checkInLateMinutes;

    @Transactional(rollbackFor = Exception.class)
    public BookingVO checkIn(Long bookingId, Long seatId, Long userId, String code) {
        Seat seat = seatMapper.selectByIdForUpdate(seatId);
        User student = userMapper.selectByIdForUpdate(userId);
        // 定位时读到的状态可能已变化，两把锁都拿到后再确认归属和状态。
        Booking booking = checkInMapper.selectById(bookingId);
        if (booking == null) {
            throw new BusinessException(ResultCode.BOOKING_NOT_FOUND);
        }
        if (!booking.getUserId().equals(userId)) {
            throw new BusinessException(ResultCode.FORBIDDEN);
        }
        if (student == null || student.getStatus() != UserConstants.STATUS_NORMAL) {
            throw new BusinessException(ResultCode.ACCOUNT_DISABLED);
        }
        checkPending(booking.getStatus());
        checkResource(booking, seat);
        LocalDateTime now = LocalDateTime.now();
        checkWindow(booking.getStartTime(), now);
        if (code == null || !code.matches("[0-9]{4}") || !code.equals(booking.getCheckInCode())) {
            throw new BusinessException(ResultCode.CHECK_IN_CODE_ERROR);
        }

        checkPrevious(checkInMapper.selectUsingByUser(userId, bookingId), now, ResultCode.USER_STILL_CHECKED_IN);
        checkPrevious(checkInMapper.selectUsingSeat(seatId, bookingId), now, ResultCode.SEAT_STILL_IN_USE);
        if (checkInMapper.markCheckedIn(bookingId, now) == 0) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约状态已变化，请刷新后重试");
        }
        long lateMinutes = Duration.between(booking.getStartTime(), now).toMinutes();
        if (lateMinutes > 0) {
            // 迟到但在窗口内：不扣分，只记日志，答辩时可以演示"迟到签到"
            log.info("签到成功（迟到 {} 分钟）：bookingId={}, userId={}", lateMinutes, bookingId, userId);
        } else {
            log.info("签到成功：bookingId={}, userId={}", bookingId, userId);
        }
        return bookingService.detail(bookingId, userId, false);
    }

    private void checkPending(String status) {
        if (BookingStatus.CHECKED_IN.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "已签到，无需重复签到");
        }
        if (BookingStatus.NO_SHOW.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约已超时未签到，座位已释放，请重新预约");
        }
        if (BookingStatus.COMPLETED.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "本次预约已结束，不能再签到");
        }
        if (BookingStatus.CANCELLED.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约已取消，不能签到");
        }
        if (!BookingStatus.PENDING_CHECKIN.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED,
                    "当前预约状态为「" + BookingStatus.textOf(status) + "」，不能签到");
        }
    }

    private void checkResource(Booking booking, Seat seat) {
        if (seat == null || !booking.getSeatId().equals(seat.getId())) {
            throw new BusinessException(ResultCode.SEAT_NOT_FOUND, "预约座位已变化，请刷新后重试");
        }
        if (RoomConstants.SEAT_STATUS_DISABLED.equals(seat.getStatus())) {
            throw new BusinessException(ResultCode.SEAT_DISABLED, "该座位已停用，签到失败，请联系管理员换座");
        }
        Room room = roomMapper.selectById(seat.getRoomId());
        if (room == null) {
            throw new BusinessException(ResultCode.ROOM_NOT_FOUND);
        }
        if (!RoomConstants.ROOM_STATUS_OPEN.equals(room.getStatus())) {
            throw new BusinessException(ResultCode.ROOM_CLOSED, "自习室当前未开放，暂时不能签到");
        }
    }

    public void checkWindow(LocalDateTime start, LocalDateTime now) {
        LocalDateTime earliest = start.minusMinutes(checkInEarlyMinutes);
        LocalDateTime latest = start.plusMinutes(checkInLateMinutes);
        if (now.isBefore(earliest)) {
            throw new BusinessException(ResultCode.CHECK_IN_WINDOW_CLOSED, "签到还没开始，最早 " + fmt(earliest) + " 可签到");
        }
        if (now.isAfter(latest)) {
            throw new BusinessException(ResultCode.CHECK_IN_WINDOW_CLOSED,
                    "签到已截止（" + fmt(latest) + "），座位将被自动释放，请重新预约");
        }
    }

    private void checkPrevious(List<Booking> previous, LocalDateTime now, ResultCode conflict) {
        for (Booking booking : previous) {
            if (booking.getEndTime().isAfter(now)) {
                throw new BusinessException(conflict);
            }
            completeExpired(booking, now);
        }
    }

    public void completeExpired(Booking booking, LocalDateTime now) {
        if (booking == null || !BookingStatus.CHECKED_IN.name().equals(booking.getStatus())
                || booking.getEndTime().isAfter(now)) {
            return;
        }
        // 签到与定时任务可能同时发现到期，只有成功结束前单的一方通知学生。
        if (checkInMapper.markCompleted(booking.getId(), booking.getEndTime()) == 0) {
            return;
        }
        log.info("预约到点自动完成：bookingId={}", booking.getId());
        Seat seat = seatMapper.selectById(booking.getSeatId());
        Room room = seat == null ? null : roomMapper.selectById(seat.getRoomId());
        notifyProducer.publishAfterCommit(NotifyMessages.completed(booking, seat, room));
    }

    private String fmt(LocalDateTime time) {
        return time == null ? null : CommonConstants.DATE_TIME_FORMATTER.format(time);
    }
}
