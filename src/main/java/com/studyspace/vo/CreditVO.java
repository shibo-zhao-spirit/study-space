package com.studyspace.vo;

import lombok.Data;

import java.util.List;

/** 信用分、近期违约和预约权限一并返回，页面无需推断禁约状态。 */
@Data
public class CreditVO {

    /** 当前信用分 */
    private Integer creditScore;

    /** 禁约限制线，低于它不能预约（来自 booking.credit-limit） */
    private Integer limitScore;

    /** 同时检查账号状态、信用分和禁约期限。 */
    private Boolean canBook;

    /** 禁止预约截止时间，null 表示没被限制 */
    private String banUntil;

    /** 给前端直接显示的说明文字，前端不用自己拼文案 */
    private String message;

    /** 最近 N 天内违约次数（撤销的不算），N 见 violation.recent-days */
    private Integer recentViolationCount;

    /** 最近 N 天违约明细，按发生时间倒序，条数上限见 violation.recent-limit */
    private List<ViolationVO> recentViolations;
}
