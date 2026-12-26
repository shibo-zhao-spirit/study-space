package com.studyspace.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.studyspace.entity.Room;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 自习室 Mapper
 */
public interface RoomMapper extends BaseMapper<Room> {
    @Select("SELECT * FROM room WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    Room selectByIdForUpdate(@Param("id") Long id);
}
