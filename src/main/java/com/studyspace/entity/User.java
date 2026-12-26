package com.studyspace.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 表名用反引号包裹，避免与数据库关键字冲突。 */
@Data
@TableName("`user`")
public class User {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 学号，登录账号 */
    private String studentNo;

    /** BCrypt 加密后的密码，禁止存明文 */
    private String password;

    private String nickname;

    private String email;

    private String phone;

    /** 角色：STUDENT / ADMIN */
    private String role;

    /** 信用分，初始 100 */
    private Integer creditScore;

    /** 禁止预约截止时间，信用分低于 60 时写入 */
    private LocalDateTime banUntil;

    /** 1 正常 / 0 禁用 */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
