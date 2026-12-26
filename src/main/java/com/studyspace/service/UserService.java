package com.studyspace.service;

import com.studyspace.dto.ChangePasswordRequest;
import com.studyspace.dto.LoginRequest;
import com.studyspace.dto.PageResult;
import com.studyspace.dto.RegisterRequest;
import com.studyspace.dto.UpdateProfileRequest;
import com.studyspace.vo.LoginVO;
import com.studyspace.vo.UserVO;

public interface UserService {

    UserVO register(RegisterRequest request);

    LoginVO login(LoginRequest request);

    void logout(String token);

    UserVO getProfile(Long userId);

    PageResult<UserVO> pageUsers(int page, int size, String keyword, Integer status);

    void updateStatus(Long userId, Long operatorId, int status);

    UserVO updateProfile(Long userId, UpdateProfileRequest request);

    /** 修改密码：校验原密码后更新，并销毁当前会话，旧令牌立即失效，需重新登录 */
    void changePassword(Long userId, ChangePasswordRequest request);
}
