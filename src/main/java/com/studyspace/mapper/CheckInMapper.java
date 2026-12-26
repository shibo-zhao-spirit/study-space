package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.entity.Booking;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

public interface CheckInMapper extends BaseMapper<Booking> {

    @Select("SELECT seat_id FROM booking WHERE id = #{id}")
    Long selectSeatId(@Param("id") Long id);

    @Select("""
            SELECT * FROM booking
            WHERE seat_id = #{seatId} AND status = 'CHECKED_IN' AND id <> #{bookingId}
            ORDER BY id
            """)
    List<Booking> selectUsingSeat(@Param("seatId") Long seatId, @Param("bookingId") Long bookingId);

    @Select("""
            SELECT * FROM booking
            WHERE user_id = #{userId} AND status = 'CHECKED_IN' AND id <> #{bookingId}
            ORDER BY id
            """)
    List<Booking> selectUsingByUser(@Param("userId") Long userId, @Param("bookingId") Long bookingId);

    /** 签到成功即清空一次性签到码。 */
    @Update("""
            UPDATE booking
               SET status = 'CHECKED_IN',
                   check_in_time = #{time},
                   check_in_code = NULL,
                   update_time = NOW()
             WHERE id = #{id}
               AND status = 'PENDING_CHECKIN'
            """)
    int markCheckedIn(@Param("id") Long id, @Param("time") LocalDateTime time);

    /** 已完成的预约不再占座，提前签退即可释放。 */
    @Update("""
            UPDATE booking
               SET status = 'COMPLETED',
                   check_out_time = #{time},
                   update_time = NOW()
             WHERE id = #{id}
               AND status = 'CHECKED_IN'
            """)
    int markCompleted(@Param("id") Long id, @Param("time") LocalDateTime time);

    /** 超时未签到：待签到 → 违约 */
    @Update("""
            UPDATE booking
               SET status = 'NO_SHOW',
                   update_time = NOW()
             WHERE id = #{id}
               AND status = 'PENDING_CHECKIN'
            """)
    int markNoShow(@Param("id") Long id);

    /** 截止时刻仍可签到，严格超过截止时间才判违约。 */
    @Select("""
            SELECT id
            FROM booking
            WHERE status = 'PENDING_CHECKIN'
              AND start_time < #{deadline}
            ORDER BY start_time
            """)
    List<Long> selectTimeoutIds(@Param("deadline") LocalDateTime deadline);

    /** 找出已经签到、但结束时间已过的预约，交给定时任务自动完成 */
    @Select("""
            SELECT id
            FROM booking
            WHERE status = 'CHECKED_IN'
              AND end_time <= #{now}
            ORDER BY end_time
            """)
    List<Long> selectFinishedIds(@Param("now") LocalDateTime now);
}
