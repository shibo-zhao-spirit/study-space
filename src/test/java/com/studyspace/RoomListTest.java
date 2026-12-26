package com.studyspace;

import com.studyspace.dto.PageResult;
import com.studyspace.dto.RoomRequest;
import com.studyspace.vo.RoomVO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RoomListTest extends BookingTestData {
    @Test
    void listReflectsCreateUpdateAndDeleteImmediately() {
        String keyword = "列表-" + suffix;
        RoomRequest request = roomChange("OPEN", 8, 20);
        request.setName(keyword);
        assertEquals(0, roomService.pageRooms(1, 10, null, keyword).getTotal());

        Long id = roomService.createRoom(request).getId();
        try {
            PageResult<RoomVO> created = roomService.pageRooms(1, 10, null, keyword);
            assertEquals(1, created.getTotal());
            assertEquals(id, created.getList().get(0).getId());

            request.setName(keyword + "-更新");
            request.setStatus("MAINTENANCE");
            roomService.updateRoom(id, request);
            RoomVO updated = roomService.pageRooms(1, 10, null, keyword).getList().get(0);
            assertEquals(request.getName(), updated.getName());
            assertEquals("MAINTENANCE", updated.getStatus());
            assertEquals(0, roomService.pageRooms(1, 10, "OPEN", keyword).getTotal());

            // 绕过业务层修改数据，确认同样的查询条件也能立即读到数据库的新值。
            jdbc.update("UPDATE room SET floor = 2 WHERE id = ?", id);
            assertEquals(2, roomService.pageRooms(1, 10, null, keyword).getList().get(0).getFloor());

            roomService.deleteRoom(id);
            assertEquals(0, roomService.pageRooms(1, 10, null, keyword).getTotal());
        } finally {
            jdbc.update("DELETE FROM room WHERE id = ?", id);
        }
    }
}
