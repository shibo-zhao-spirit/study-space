package com.studyspace.service.impl;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.vo.BookingVO;
import com.studyspace.vo.CheckInCodeVO;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.enums.BookingStatus;
import com.studyspace.enums.ViolationType;
import com.studyspace.mapper.CheckInMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mapper.UserMapper;
import com.studyspace.mq.NotifyMessages;
import com.studyspace.mq.NotifyProducer;
import com.studyspace.service.BookingService;
import com.studyspace.service.CheckInService;
import com.studyspace.service.ViolationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CheckInServiceImpl implements CheckInService {

    private final CheckInMapper checkInMapper;
    private final CheckInTransaction checkInTransaction;
    private final SeatMapper seatMapper;
    private final RoomMapper roomMapper;
    private final UserMapper userMapper;
    private final BookingService bookingService;
    private final ViolationService violationService;
    private final NotifyProducer notifyProducer;

    /** 签到窗口：开始前多少分钟开放签到 */
    @Value("${booking.check-in-early-minutes:15}")
    private int checkInEarlyMinutes;
    /** 签到窗口：开始后多少分钟截止签到 */
    @Value("${booking.check-in-late-minutes:15}")
    private int checkInLateMinutes;


    @Override
    public BookingVO checkIn(Long bookingId, Long userId, String code) {
        // 在事务外只查座位编号，避免在等待行锁前固定预约状态。
        Long seatId = checkInMapper.selectSeatId(bookingId);
        if (seatId == null) {
            throw new BusinessException(ResultCode.BOOKING_NOT_FOUND);
        }
        return checkInTransaction.checkIn(bookingId, seatId, userId, code);
    }


    @Override
    public CheckInCodeVO checkInCode(Long bookingId, Long viewerId, boolean admin) {
        Booking booking = requireBooking(bookingId);
        // 管理员可以查码核对，但不能代签到。
        if (!admin && !booking.getUserId().equals(viewerId)) {
            throw new BusinessException(ResultCode.FORBIDDEN);
        }
        Seat seat = seatMapper.selectById(booking.getSeatId());
        Room room = seat == null ? null : roomMapper.selectById(seat.getRoomId());
        LocalDateTime windowStart = booking.getStartTime().minusMinutes(checkInEarlyMinutes);
        LocalDateTime windowEnd = booking.getStartTime().plusMinutes(checkInLateMinutes);
        return CheckInCodeVO.of(booking, seat, room, windowStart, windowEnd, LocalDateTime.now());
    }


    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingVO checkOut(Long bookingId, Long userId) {
        Booking booking = requireBooking(bookingId);
        if (!booking.getUserId().equals(userId)) {
            throw new BusinessException(ResultCode.FORBIDDEN);
        }

        String status = booking.getStatus();
        if (BookingStatus.PENDING_CHECKIN.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "还没有签到，不能签退");
        }
        if (BookingStatus.COMPLETED.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "本次预约已结束，无需重复签退");
        }
        if (BookingStatus.NO_SHOW.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约已超时未签到，座位已释放，无需签退");
        }
        if (BookingStatus.CANCELLED.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约已取消，无需签退");
        }
        if (!BookingStatus.CHECKED_IN.name().equals(status)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED,
                    "当前预约状态为「" + BookingStatus.textOf(status) + "」，不能签退");
        }

        // 按结束时间封顶，避免签退过晚虚增时长。
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime outTime = now.isAfter(booking.getEndTime()) ? booking.getEndTime() : now;

        if (checkInMapper.markCompleted(bookingId, outTime) == 0) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约状态已变化，请刷新后重试");
        }
        log.info("签退成功：bookingId={}, userId={}, 是否提前={}", bookingId, userId, outTime.isBefore(booking.getEndTime()));
        return bookingService.detail(bookingId, userId, false);
    }


    @Override
    public List<Long> findTimeoutBookingIds() {
        // 只有超过截止时刻仍未签到才算违约。
        return checkInMapper.selectTimeoutIds(LocalDateTime.now().minusMinutes(checkInLateMinutes));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markNoShow(Long bookingId) {
        Booking booking = checkInMapper.selectById(bookingId);
        if (booking == null || !BookingStatus.PENDING_CHECKIN.name().equals(booking.getStatus())) {
            return;
        }
        // 与签到先锁学生再改预约的顺序一致，避免判违约时先占住预约行再等待学生行。
        userMapper.selectByIdForUpdate(booking.getUserId());
        if (checkInMapper.markNoShow(bookingId) == 0) {
            return;
        }
        int points = violationService.recordBookingViolation(booking.getUserId(), bookingId, ViolationType.NO_SHOW);
        log.info("超时未签到判违约：bookingId={}, userId={}, 扣分={}", bookingId, booking.getUserId(), points);

        // 重复处理时扣分值为零，不再发送违约通知。
        if (points > 0) {
            Seat seat = seatMapper.selectById(booking.getSeatId());
            Room room = seat == null ? null : roomMapper.selectById(seat.getRoomId());
            User user = userMapper.selectById(booking.getUserId());
            notifyProducer.publishAfterCommit(NotifyMessages.noShow(
                    booking, seat, room, points,
                    user == null ? null : user.getCreditScore(),
                    "请按时签到，避免再次违约扣分"));
        }
    }

    @Override
    public List<Long> findFinishedBookingIds() {
        return checkInMapper.selectFinishedIds(LocalDateTime.now());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void completeExpired(Long bookingId) {
        checkInTransaction.completeExpired(checkInMapper.selectById(bookingId), LocalDateTime.now());
    }


    private Booking requireBooking(Long bookingId) {
        Booking booking = checkInMapper.selectById(bookingId);
        if (booking == null) {
            throw new BusinessException(ResultCode.BOOKING_NOT_FOUND);
        }
        return booking;
    }
}
