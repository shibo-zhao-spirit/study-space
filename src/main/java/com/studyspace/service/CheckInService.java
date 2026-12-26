package com.studyspace.service;

import com.studyspace.vo.BookingVO;
import com.studyspace.vo.CheckInCodeVO;

import java.util.List;

public interface CheckInService {

    BookingVO checkIn(Long bookingId, Long userId, String code);

    CheckInCodeVO checkInCode(Long bookingId, Long viewerId, boolean admin);

    BookingVO checkOut(Long bookingId, Long userId);

    /** 定时任务用：找出超过签到截止时间还是待签到的预约 id */
    List<Long> findTimeoutBookingIds();

    /** 定时任务用：把一条超时预约判为违约、扣分并释放座位（单独事务） */
    void markNoShow(Long bookingId);

    /** 定时任务用：找出已签到且已过结束时间的预约 id */
    List<Long> findFinishedBookingIds();

    /** 定时任务用：把一条到点的预约自动完成（单独事务） */
    void completeExpired(Long bookingId);
}
