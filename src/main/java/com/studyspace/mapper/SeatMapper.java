package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.entity.Seat;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SeatMapper extends BaseMapper<Seat> {

    @Select("SELECT id FROM seat WHERE room_id = #{roomId} AND deleted = 0 ORDER BY id FOR UPDATE")
    List<Long> lockRoomSeats(@Param("roomId") Long roomId);

    /** 同一座位的并发请求先排队，拿到行锁后再查冲突。 */
    @Select("SELECT * FROM `seat` WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    Seat selectByIdForUpdate(@Param("id") Long id);

    /** 重建前确认没有预约历史。逻辑删除仍占用座位号唯一索引，因此需要物理删除。 */
    @Delete("DELETE FROM `seat` WHERE room_id = #{roomId}")
    int physicalDeleteByRoomId(@Param("roomId") Long roomId);
}
