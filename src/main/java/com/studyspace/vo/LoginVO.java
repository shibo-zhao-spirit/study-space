package com.studyspace.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class LoginVO {

    /** 访问令牌，之后每个请求放在请求头 Authorization: Bearer {token} */
    private String token;

    /** 固定 Bearer */
    private String tokenType;

    /** 有效期（秒） */
    private Long expiresIn;

    private UserVO user;
}
