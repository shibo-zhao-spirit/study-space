package com.studyspace.constants;

public final class UserConstants {

    private UserConstants() {
    }

    /** 用户状态：正常（非该值视为禁用） */
    public static final int STATUS_NORMAL = 1;

    /** 学生注册时的默认角色 */
    public static final String ROLE_STUDENT = "STUDENT";

    /** 管理员角色 */
    public static final String ROLE_ADMIN = "ADMIN";

    /** 新账号的初始信用分，也用于缺少分数时的默认值。 */
    public static final int DEFAULT_CREDIT_SCORE = 100;
}
