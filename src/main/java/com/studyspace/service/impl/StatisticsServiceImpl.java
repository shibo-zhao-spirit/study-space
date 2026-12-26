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
    public AdminStatisticsVO get(int days) {
        if (days != 7 && days != 30 && days != 90) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "统计周期只能选 7、30 或 90 天");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = now.toLocalDate().minusDays(days - 1L).atStartOfDay();
        LocalDateTime until = from.plusDays(days);
        // 今天稍晚的预约也算预约量，签到和使用时间另按当前时刻判断。
        List<Booking> bookings = bookingMapper.selectList(new LambdaQueryWrapper<Booking>()
                .ge(Booking::getStartTime, from).lt(Booking::getStartTime, until));
        long violations = violationMapper.selectCount(new LambdaQueryWrapper<Violation>()
                .ge(Violation::getHappenTime, from).lt(Violation::getHappenTime, until)
                .eq(Violation::getRevoked, 0));
        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>().orderByAsc(Room::getId));
        List<Seat> seats = seatMapper.selectList(new LambdaQueryWrapper<>());
        StatisticsReport report = new StatisticsReport(from, now, rooms, seats);
        report.countBookings(bookings, checkInLateMinutes);
        report.calculateUsage(bookings);
        return report.buildCharts(violations);
    }
}
