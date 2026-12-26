package com.studyspace.controller;

import com.studyspace.common.Result;
import com.studyspace.dto.ChangePasswordRequest;
import com.studyspace.dto.UpdateProfileRequest;
import com.studyspace.vo.UserVO;
import com.studyspace.security.SecurityUtils;
import com.studyspace.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    public Result<UserVO> me() {
        return Result.success(userService.getProfile(SecurityUtils.currentUserId()));
    }

    @PutMapping
    public Result<UserVO> updateMe(@Valid @RequestBody UpdateProfileRequest request) {
        return Result.success("修改成功", userService.updateProfile(SecurityUtils.currentUserId(), request));
    }

    /** 修改密码：改完旧令牌立即失效，前端应跳回登录页用新密码重新登录 */
    @PutMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(SecurityUtils.currentUserId(), request);
        return Result.success("密码修改成功，请重新登录", null);
    }
}
