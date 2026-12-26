package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.entity.User;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/** 信用分在数据库中直接加减，避免并发写回旧分数。 */
public interface UserMapper extends BaseMapper<User> {

    @Select("SELECT * FROM `user` WHERE id = #{id} FOR UPDATE")
    User selectByIdForUpdate(@Param("id") Long id);

    @Select("""
            SELECT id FROM `user`
            WHERE student_no LIKE CONCAT('%', #{keyword}, '%') OR nickname LIKE CONCAT('%', #{keyword}, '%')
            """)
    List<Long> findIdsByKeyword(@Param("keyword") String keyword);

    @Update("""
            UPDATE `user` SET credit_score = #{limit}, ban_until = NULL, update_time = NOW()
            WHERE id = #{userId} AND credit_score < #{limit}
              AND ban_until IS NOT NULL AND ban_until <= #{now}
            """)
    int recoverExpiredCredit(@Param("userId") Long userId, @Param("limit") int limit,
                             @Param("now") LocalDateTime now);

    /** 扣分后最低为零。 */
    @Update("""
            UPDATE `user`
               SET credit_score = GREATEST(0, credit_score - #{points}),
                   update_time = NOW()
             WHERE id = #{userId}
            """)
    int decreaseCredit(@Param("userId") Long userId, @Param("points") int points);

    /** 撤销违约时返还的分数不能超过满分。 */
    @Update("""
            UPDATE `user`
               SET credit_score = LEAST(#{maxScore}, credit_score + #{points}),
                   update_time = NOW()
             WHERE id = #{userId}
            """)
    int increaseCredit(@Param("userId") Long userId, @Param("points") int points, @Param("maxScore") int maxScore);

    /** 写入 / 清空禁止预约截止时间（传 null 表示解除限制） */
    @Update("""
            UPDATE `user`
               SET ban_until = #{banUntil},
                   update_time = NOW()
             WHERE id = #{userId}
            """)
    int updateBanUntil(@Param("userId") Long userId, @Param("banUntil") LocalDateTime banUntil);
}
