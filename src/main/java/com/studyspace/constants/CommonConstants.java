package com.studyspace.constants;

import java.time.format.DateTimeFormatter;

public final class CommonConstants {

    private CommonConstants() {
    }

    /** 限制单页条数，避免一次读取过多记录。 */
    public static final int MAX_PAGE_SIZE = 100;

    /** 日期时间统一格式 */
    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    /** 日期时间格式化器（DateTimeFormatter 不可变、线程安全，可以放心做成静态常量） */
    public static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
}
