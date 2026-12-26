package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.entity.Violation;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface ViolationMapper extends BaseMapper<Violation> {

    /** 重复扫描同一预约时避免再次扣分。 */
    @Select("""
            SELECT COUNT(*)
            FROM violation
            WHERE booking_id = #{bookingId}
            """)
    long countByBooking(@Param("bookingId") Long bookingId);

    /** 只更新未撤销的记录，防止多次返分。 */
    @Update("""
            UPDATE violation
               SET revoked = 1,
                   revoke_time = #{revokeTime},
                   operator_id = #{operatorId},
                   reason = #{reason},
                   update_time = NOW()
             WHERE id = #{id}
               AND revoked = 0
            """)
    int markRevoked(@Param("id") Long id,
                    @Param("revokeTime") LocalDateTime revokeTime,
                    @Param("operatorId") Long operatorId,
                    @Param("reason") String reason);
}
