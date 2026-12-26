package com.studyspace.controller;

import com.studyspace.common.Result;
import com.studyspace.vo.BookingVO;
import com.studyspace.vo.CheckInCodeVO;
import com.studyspace.dto.CheckInRequest;
import com.studyspace.security.LoginUser;
import com.studyspace.security.SecurityUtils;
import com.studyspace.service.CheckInService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理员可以核对签到凭证，只有预约本人能签到和签退。 */
@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class CheckInController {

    private final CheckInService checkInService;

    @PostMapping("/{id}/check-in")
    public Result<BookingVO> checkIn(@PathVariable Long id, @Valid @RequestBody CheckInRequest request) {
        BookingVO vo = checkInService.checkIn(id, SecurityUtils.currentUserId(), request.getCode());
        String message = vo.isLateCheckIn()
                ? "签到成功，比预约时间晚了 " + vo.getLateMinutes() + " 分钟"
                : "签到成功";
        return Result.success(message, vo);
    }

    @GetMapping("/{id}/check-in-code")
    public Result<CheckInCodeVO> checkInCode(@PathVariable Long id) {
        LoginUser user = SecurityUtils.currentUser();
        return Result.success(checkInService.checkInCode(id, user.getId(), SecurityUtils.isAdmin(user)));
    }

    @PostMapping("/{id}/check-out")
    public Result<BookingVO> checkOut(@PathVariable Long id) {
        BookingVO vo = checkInService.checkOut(id, SecurityUtils.currentUserId());
        String message = vo.isEarlyCheckOut()
                ? "签退成功，本次预约已提前结束，座位已释放"
                : "签退成功，本次预约已完成";
        return Result.success(message, vo);
    }
}
