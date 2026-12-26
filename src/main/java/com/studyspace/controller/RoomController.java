package com.studyspace.controller;

import com.studyspace.common.Result;
import com.studyspace.dto.PageResult;
import com.studyspace.dto.RoomRequest;
import com.studyspace.vo.RoomVO;
import com.studyspace.dto.SeatBatchRequest;
import com.studyspace.vo.SeatLayoutVO;
import com.studyspace.vo.SeatVO;
import com.studyspace.vo.RecommendedSeatVO;
import com.studyspace.security.SecurityUtils;
import com.studyspace.service.RoomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @GetMapping
    public Result<PageResult<RoomVO>> list(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int size,
                                           @RequestParam(required = false) String status,
                                           @RequestParam(required = false) String keyword) {
        return Result.success(roomService.pageRooms(page, size, status, keyword));
    }

    @GetMapping("/{id}")
    public Result<RoomVO> detail(@PathVariable Long id) {
        return Result.success(roomService.getRoom(id));
    }

    @PostMapping
    public Result<RoomVO> create(@Valid @RequestBody RoomRequest request) {
        return Result.success("新增成功", roomService.createRoom(request));
    }

    @PutMapping("/{id}")
    public Result<RoomVO> update(@PathVariable Long id, @Valid @RequestBody RoomRequest request) {
        return Result.success("修改成功", roomService.updateRoom(id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        roomService.deleteRoom(id);
        return Result.success("删除成功", null);
    }

    @GetMapping("/{id}/seats")
    public Result<SeatLayoutVO> seats(@PathVariable Long id) {
        return Result.success(roomService.getSeatLayout(id));
    }

    @PostMapping("/{id}/seats/batch")
    public Result<SeatLayoutVO> generateSeats(@PathVariable Long id,
                                              @Valid @RequestBody SeatBatchRequest request) {
        return Result.success("座位生成成功", roomService.generateSeats(id, request));
    }

    @GetMapping("/{id}/free-seats")
    public Result<List<SeatVO>> freeSeats(@PathVariable Long id,
                                          @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date,
                                          @RequestParam String startTime,
                                          @RequestParam String endTime) {
        return Result.success(roomService.listFreeSeats(id, date, startTime, endTime, SecurityUtils.currentUserId()));
    }

    @GetMapping("/{id}/recommended-seats")
    public Result<List<RecommendedSeatVO>> recommendedSeats(@PathVariable Long id,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate date,
            @RequestParam String startTime, @RequestParam String endTime,
            @RequestParam(defaultValue = "5") int limit) {
        if (limit < 1 || limit > 20) throw new com.studyspace.common.BusinessException(com.studyspace.common.ResultCode.PARAM_ERROR, "limit 范围应为 1-20");
        return Result.success(roomService.recommendSeats(id, date, startTime, endTime, limit, SecurityUtils.currentUser().getId()));
    }
}
