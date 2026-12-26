package com.studyspace.service;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.constants.RoomConstants;
import com.studyspace.entity.Room;
import com.studyspace.mapper.BookingMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Component
public class BookingRules {
    private final BookingMapper bookingMapper;
    private final int advanceDays;
    private final int minDurationMinutes;
    private final int maxDurationMinutes;
    private final int dailyLimit;
    private final int cancelFreeMinutes;

    public BookingRules(BookingMapper bookingMapper,
                        @Value("${booking.advance-days}") int advanceDays,
                        @Value("${booking.min-duration-minutes}") int minDurationMinutes,
                        @Value("${booking.max-duration-minutes}") int maxDurationMinutes,
                        @Value("${booking.daily-limit}") int dailyLimit,
                        @Value("${booking.cancel-free-minutes}") int cancelFreeMinutes) {
        this.bookingMapper = bookingMapper;
        this.advanceDays = advanceDays;
        this.minDurationMinutes = minDurationMinutes;
        this.maxDurationMinutes = maxDurationMinutes;
        this.dailyLimit = dailyLimit;
        this.cancelFreeMinutes = cancelFreeMinutes;
    }

    public int getMinDurationMinutes() {
        return minDurationMinutes;
    }

    public boolean hasCancelPenalty(LocalDateTime start, LocalDateTime now, boolean admin) {
        return !admin && !now.isBefore(start.minusMinutes(cancelFreeMinutes));
    }

    public void checkBookingTime(Room room, LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        if (start == null || end == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "预约起止时间不能为空");
        }
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "一次预约必须在同一天内开始和结束");
        }
        if (start.toLocalDate().isAfter(now.toLocalDate().plusDays(advanceDays))) {
            throw new BusinessException(ResultCode.BOOKING_DATE_OUT_OF_RANGE, "最多可提前 " + advanceDays + " 天预约");
        }
        if (!start.isBefore(end)) {
            throw new BusinessException(ResultCode.BOOKING_TIME_INVALID);
        }
        if (!start.isAfter(now)) {
            throw new BusinessException(ResultCode.BOOKING_TIME_PAST);
        }
        // 直接比较结束时刻，避免把 240 分 1 秒截成 240 分钟。
        if (end.isBefore(start.plusMinutes(minDurationMinutes))) {
            throw new BusinessException(ResultCode.BOOKING_DURATION_TOO_SHORT,
                    "单次预约不能少于 " + minDurationMinutes + " 分钟");
        }
        if (end.isAfter(start.plusMinutes(maxDurationMinutes))) {
            throw new BusinessException(ResultCode.BOOKING_DURATION_TOO_LONG,
                    "单次预约不能超过 " + maxDurationMinutes + " 分钟");
        }
        if (!RoomConstants.ROOM_STATUS_OPEN.equals(room.getStatus())) {
            throw new BusinessException(ResultCode.ROOM_CLOSED);
        }
        if (start.toLocalTime().isBefore(room.getOpenTime()) || end.toLocalTime().isAfter(room.getCloseTime())) {
            throw new BusinessException(ResultCode.OUT_OF_OPEN_TIME,
                    "预约时间需在开放时间 " + room.getOpenTime() + " - " + room.getCloseTime() + " 之内");
        }
    }

    public void checkDailyLimit(Long userId, LocalDate date) {
        long count = bookingMapper.countUserBookingsOnDay(userId, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        if (count >= dailyLimit) {
            throw new BusinessException(ResultCode.BOOKING_DAILY_LIMIT,
                    date + " 已预约 " + count + " 次，每人每天最多 " + dailyLimit + " 次");
        }
    }
}
