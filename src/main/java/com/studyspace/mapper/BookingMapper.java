package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.dto.SeatOccupancy;
import com.studyspace.dto.SeatTypeCount;
import com.studyspace.entity.Booking;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** 新开始早于旧结束且新结束晚于旧开始才冲突，边界相接可以接续。 */
public interface BookingMapper extends BaseMapper<Booking> {

    @Update("UPDATE booking SET booking_no = #{bookingNo} WHERE id = #{id}")
    int updateBookingNo(@Param("id") Long id, @Param("bookingNo") String bookingNo);

    /** 按座位当前类型归类，一次查完所有历史，避免逐单查座。 */
    @Select("""
            SELECT s.seat_type AS seatType, COUNT(*) AS bookingCount
            FROM booking b JOIN seat s ON s.id = b.seat_id AND s.deleted = 0
            WHERE b.user_id = #{userId} AND b.status IN ('CHECKED_IN', 'COMPLETED')
            GROUP BY s.seat_type
            """)
    List<SeatTypeCount> countSeatTypes(@Param("userId") Long userId);

    @Select("""
            SELECT b.seat_id AS seatId, b.start_time AS startTime, b.end_time AS endTime
            FROM booking b JOIN seat s ON s.id = b.seat_id AND s.deleted = 0
            WHERE s.room_id = #{roomId} AND b.status IN ('PENDING_CHECKIN', 'CHECKED_IN')
              AND b.start_time < #{dayEnd} AND b.end_time > #{dayStart}
            """)
    List<Booking> selectRoomDay(@Param("roomId") Long roomId, @Param("dayStart") LocalDateTime dayStart,
                                @Param("dayEnd") LocalDateTime dayEnd);

    /** 仅待签到和使用中占用预约时段。 */
    @Select("""
            SELECT b.seat_id AS seatId, b.status AS status
            FROM booking b
            JOIN seat s ON s.id = b.seat_id AND s.deleted = 0
            WHERE s.room_id = #{roomId}
              AND b.status IN ('PENDING_CHECKIN', 'CHECKED_IN')
              AND b.start_time < #{endTime}
              AND b.end_time > #{startTime}
            """)
    List<SeatOccupancy> selectOccupancy(@Param("roomId") Long roomId,
                                        @Param("startTime") LocalDateTime startTime,
                                        @Param("endTime") LocalDateTime endTime);

    @Select("""
            SELECT b.seat_id AS seatId, b.status AS status
            FROM booking b
            JOIN seat s ON s.id = b.seat_id AND s.deleted = 0
            WHERE s.room_id = #{roomId} AND b.end_time > #{now}
              AND (b.status = 'CHECKED_IN' OR (b.status = 'PENDING_CHECKIN' AND b.start_time <= #{now}))
            """)
    List<SeatOccupancy> selectCurrentOccupancy(@Param("roomId") Long roomId, @Param("now") LocalDateTime now);

    @Select("""
            SELECT COUNT(*)
            FROM booking b
            JOIN seat s ON s.id = b.seat_id
            WHERE s.room_id = #{roomId}
              AND b.status IN ('PENDING_CHECKIN', 'CHECKED_IN')
            """)
    long countActiveByRoom(@Param("roomId") Long roomId);

    @Select("""
            SELECT COUNT(*) FROM booking b JOIN seat s ON s.id = b.seat_id
            WHERE s.room_id = #{roomId} AND b.status IN ('PENDING_CHECKIN', 'CHECKED_IN')
              AND (TIME(b.start_time) < #{open} OR TIME(b.end_time) > #{close})
            """)
    long countOutsideHours(@Param("roomId") Long roomId, @Param("open") LocalTime open, @Param("close") LocalTime close);

    @Select("SELECT COUNT(*) FROM booking WHERE seat_id = #{seatId} AND status IN ('PENDING_CHECKIN','CHECKED_IN')")
    long countActiveBySeat(@Param("seatId") Long seatId);

    @Select("SELECT COUNT(*) FROM booking WHERE user_id = #{userId} AND status IN ('PENDING_CHECKIN','CHECKED_IN')")
    long countActiveByUser(@Param("userId") Long userId);

    @Select("""
            SELECT COUNT(*)
            FROM booking b
            JOIN seat s ON s.id = b.seat_id
            WHERE s.room_id = #{roomId}
            """)
    long countAllByRoom(@Param("roomId") Long roomId);

    @Select("""
            SELECT COUNT(*)
            FROM booking
            WHERE seat_id = #{seatId}
              AND status IN ('PENDING_CHECKIN', 'CHECKED_IN')
              AND start_time < #{endTime}
              AND end_time > #{startTime}
            """)
    long countSeatOverlap(@Param("seatId") Long seatId,
                          @Param("startTime") LocalDateTime startTime,
                          @Param("endTime") LocalDateTime endTime);

    @Select("""
            SELECT COUNT(*)
            FROM booking
            WHERE user_id = #{userId}
              AND status IN ('PENDING_CHECKIN', 'CHECKED_IN')
              AND start_time < #{endTime}
              AND end_time > #{startTime}
            """)
    long countUserOverlap(@Param("userId") Long userId,
                          @Param("startTime") LocalDateTime startTime,
                          @Param("endTime") LocalDateTime endTime);

    /** 已取消的预约不计入当日次数。 */
    @Select("""
            SELECT COUNT(*)
            FROM booking
            WHERE user_id = #{userId}
              AND status <> 'CANCELLED'
              AND start_time >= #{dayStart}
              AND start_time < #{dayEnd}
            """)
    long countUserBookingsOnDay(@Param("userId") Long userId,
                               @Param("dayStart") LocalDateTime dayStart,
                               @Param("dayEnd") LocalDateTime dayEnd);

    /** 只更新待签到记录，防止并发重复取消。 */
    @Update("""
            UPDATE booking
               SET status = 'CANCELLED',
                   cancel_reason = #{reason},
                   update_time = NOW()
             WHERE id = #{id}
               AND status = 'PENDING_CHECKIN'
            """)
    int markCancelled(@Param("id") Long id, @Param("reason") String reason);

    /** 提醒区间左闭右开，避免相邻两轮重复选中同一预约。 */
    @Select("""
            SELECT *
            FROM booking
            WHERE status = 'PENDING_CHECKIN'
              AND start_time >= #{from}
              AND start_time < #{to}
            ORDER BY start_time
            """)
    List<Booking> selectUpcoming(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
