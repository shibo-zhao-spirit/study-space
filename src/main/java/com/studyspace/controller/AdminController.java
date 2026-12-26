package com.studyspace.controller;

import com.studyspace.common.Result;
import com.studyspace.dto.PageResult;
import com.studyspace.dto.UpdateSeatRequest;
import com.studyspace.dto.UpdateUserStatusRequest;
import com.studyspace.security.SecurityUtils;
import com.studyspace.service.BookingService;
import com.studyspace.service.RoomService;
import com.studyspace.service.UserService;
import com.studyspace.service.ViolationService;
import com.studyspace.vo.BookingVO;
import com.studyspace.vo.CreditVO;
import com.studyspace.vo.SeatVO;
import com.studyspace.vo.UserVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final RoomService roomService;
    private final BookingService bookingService;
    private final UserService userService;
    private final ViolationService violationService;

    @PutMapping("/seats/{id}")
    public Result<SeatVO> updateSeat(@PathVariable Long id, @Valid @RequestBody UpdateSeatRequest request) {
        return Result.success("座位已更新", roomService.updateSeat(id, request));
    }

    @GetMapping("/bookings")
    public Result<PageResult<BookingVO>> bookings(@RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int size,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String keyword) {
        return Result.success(bookingService.pageAll(page, size, date, status, keyword));
    }

    @GetMapping("/users")
    public Result<PageResult<UserVO>> users(@RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int size,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Integer status) {
        return Result.success(userService.pageUsers(page, size, keyword, status));
    }

    @GetMapping("/users/{id}/credit")
    public Result<CreditVO> credit(@PathVariable Long id) {
        return Result.success(violationService.viewCredit(id));
    }

    @PutMapping("/users/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateUserStatusRequest request) {
        userService.updateStatus(id, SecurityUtils.currentUserId(), request.getStatus());
        return Result.success(request.getStatus() == 0 ? "账号已禁用，登录会话已清除" : "账号已启用", null);
    }
}
