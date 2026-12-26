package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.entity.Notification;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface NotificationMapper extends BaseMapper<Notification> {

    /** 限制接收人和未读状态，避免越权和重复更新。 */
    @Update("""
            UPDATE notification
               SET is_read = 1,
                   read_time = #{readTime},
                   update_time = NOW()
             WHERE id = #{id}
               AND user_id = #{userId}
               AND is_read = 0
            """)
    int markRead(@Param("id") Long id,
                 @Param("userId") Long userId,
                 @Param("readTime") LocalDateTime readTime);

    /** 只统计本次从未读变为已读的记录。 */
    @Update("""
            UPDATE notification
               SET is_read = 1,
                   read_time = #{readTime},
                   update_time = NOW()
             WHERE user_id = #{userId}
               AND is_read = 0
            """)
    int markAllRead(@Param("userId") Long userId, @Param("readTime") LocalDateTime readTime);

    /** 未读数：消息中心角标就靠它，只查未读所以能走 idx_user_read 索引 */
    @Select("""
            SELECT COUNT(*)
            FROM notification
            WHERE user_id = #{userId}
              AND is_read = 0
            """)
    int countUnread(@Param("userId") Long userId);
}
