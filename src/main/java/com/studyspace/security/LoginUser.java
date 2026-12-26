package com.studyspace.security;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.io.Serializable;

/** 从安全上下文获取登录身份，避免信任请求参数中的用户编号。 */
@Data
@AllArgsConstructor
public class LoginUser implements Serializable {

    private Long id;

    private String studentNo;

    private String role;
}
