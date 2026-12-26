package com.studyspace.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.Violation;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mapper.ViolationMapper;
import com.studyspace.service.StatisticsService;
import com.studyspace.vo.AdminStatisticsVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StatisticsServiceImpl implements StatisticsService {
    private final BookingMapper bookingMapper;
    private final ViolationMapper violationMapper;
    private final SeatMapper seatMapper;
    private final RoomMapper roomMapper;

    @Value("${booking.check-in-late-minutes}")
    private int checkInLateMinutes;

    @Override
    @Transactional(readOnly = true)
    public AdminStatisticsVO get(int days) {
        if (days != 7 && days != 30 && days != 90) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "统计周期只能选 7、30 或 90 天");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = now.toLocalDate().minusDays(days - 1L).atStartOfDay();
        PeriodData data = queryPeriod(from, from.plusDays(days));
        StatisticsReport report = new StatisticsReport(from, now, data.rooms, data.seats);
        report.countBookings(data.bookings, checkInLateMinutes);
        report.calculateUsage(data.bookings);
        return report.buildCharts(data.violations);
    }

    private static class PeriodData {
        List<Booking> bookings;
        long violations;
        List<Room> rooms;
        List<Seat> seats;
    }

    private PeriodData queryPeriod(LocalDateTime from, LocalDateTime until) {
        PeriodData data = new PeriodData();
        // 预约限同一天，取一次本期订单即可同时计数和合并签到时段。未签到的单仍要算预约量。
        data.bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .select(Booking::getSeatId, Booking::getStartTime, Booking::getEndTime,
                        Booking::getStatus, Booking::getCheckInTime, Booking::getCheckOutTime)
                .ge(Booking::getStartTime, from).lt(Booking::getStartTime, until)
                .orderByAsc(Booking::getSeatId, Booking::getCheckInTime));
        data.violations = violationMapper.selectCount(new LambdaQueryWrapper<Violation>()
                .ge(Violation::getHappenTime, from).lt(Violation::getHappenTime, until)
                .eq(Violation::getRevoked, 0));
        data.rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .select(Room::getId, Room::getName, Room::getStatus, Room::getOpenTime, Room::getCloseTime)
                .orderByAsc(Room::getId));
        data.seats = seatMapper.selectList(new LambdaQueryWrapper<Seat>()
                .select(Seat::getId, Seat::getRoomId, Seat::getStatus));
        return data;
    }
}
