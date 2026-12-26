package com.studyspace.controller;

import com.studyspace.common.Result;
import com.studyspace.vo.BookingVO;
import com.studyspace.dto.CreateBookingRequest;
import com.studyspace.dto.PageResult;
import com.studyspace.security.LoginUser;
import com.studyspace.security.SecurityUtils;
import com.studyspace.service.BookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 从登录令牌读取身份，防止替他人下单。 */
@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    @PostMapping
    public Result<BookingVO> create(@Valid @RequestBody CreateBookingRequest request) {
        LoginUser user = SecurityUtils.currentUser();
        return Result.success("预约成功", bookingService.create(user.getId(), request));
    }

    @GetMapping
    public Result<PageResult<BookingVO>> list(@RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int size,
                                              @RequestParam(required = false) String status) {
        return Result.success(bookingService.pageMine(SecurityUtils.currentUserId(), page, size, status));
    }

    @GetMapping("/{id}")
    public Result<BookingVO> detail(@PathVariable Long id) {
        LoginUser user = SecurityUtils.currentUser();
        return Result.success(bookingService.detail(id, user.getId(), SecurityUtils.isAdmin(user)));
    }

    /** 开始前 15 分钟内（含 15 分钟）取消扣分，管理员代取消免扣。 */
    @DeleteMapping("/{id}")
    public Result<BookingVO> cancel(@PathVariable Long id,
                                    @RequestParam(required = false) String reason) {
        LoginUser user = SecurityUtils.currentUser();
        BookingVO vo = bookingService.cancel(id, user.getId(), SecurityUtils.isAdmin(user), reason);
        boolean penalty = vo.getPenaltyPoints() != null && vo.getPenaltyPoints() > 0;
        return Result.success(penalty ? "取消成功，因临近开始时间，已扣除信用分 " + vo.getPenaltyPoints() + " 分" : "取消成功", vo);
    }
}
