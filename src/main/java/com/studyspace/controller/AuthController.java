package com.studyspace.controller;

import com.studyspace.common.Result;
import com.studyspace.dto.LoginRequest;
import com.studyspace.dto.RegisterRequest;
import com.studyspace.security.JwtAuthenticationFilter;
import com.studyspace.service.UserService;
import com.studyspace.vo.LoginVO;
import com.studyspace.vo.UserVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;

    @PostMapping("/register")
    public Result<UserVO> register(@Valid @RequestBody RegisterRequest request) {
        return Result.success("注册成功", userService.register(request));
    }

    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginRequest request) {
        return Result.success("登录成功", userService.login(request));
    }

    /** 退出时移除白名单记录，让未到期的令牌立即失效。 */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = JwtAuthenticationFilter.HEADER, required = false) String authorization) {
        if (authorization != null && authorization.startsWith(JwtAuthenticationFilter.PREFIX)) {
            userService.logout(authorization.substring(JwtAuthenticationFilter.PREFIX.length()).trim());
        }
        return Result.success("已退出登录", null);
    }
}
