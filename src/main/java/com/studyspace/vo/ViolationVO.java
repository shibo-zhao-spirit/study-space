package com.studyspace.vo;

import com.studyspace.constants.CommonConstants;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.entity.Violation;
import com.studyspace.enums.ViolationType;
import lombok.Data;

import java.time.LocalDateTime;

/** 列表同时返回关联用户和座位信息，避免页面逐条查询。 */
@Data
public class ViolationVO {

    private Long id;

    private Long userId;
    /** 违约人学号，管理员核对身份用 */
    private String studentNo;
    /** 违约人昵称 */
    private String userName;

    /** 关联预约 id，管理员手动扣分时为空 */
    private Long bookingId;
    private String bookingNo;
    /** 座位号，如 A03；手动扣分没有座位信息时为 null */
    private String seatNo;
    /** 自习室名称 */
    private String roomName;
    private String bookingTime;

    /** NO_SHOW / LATE_CANCEL / MANUAL */
    private String type;
    /** 类型中文，前端直接显示 */
    private String typeText;
    /** 本次扣减的信用分 */
    private Integer deductScore;
    /** 违约发生时间 */
    private String happenTime;
    /** 违约说明（撤销后末尾会追加撤销说明） */
    private String reason;

    /** 是否已撤销 */
    private boolean revoked;
    private String revokeTime;
    /** 撤销 / 手动扣分的操作管理员 id */
    private Long operatorId;
    private String operatorName;

    private String createTime;

    public static ViolationVO from(Violation violation, User violator, User operator,
                                   Booking booking, Seat seat, Room room) {
        ViolationVO vo = new ViolationVO();
        vo.setId(violation.getId());
        vo.setUserId(violation.getUserId());
        vo.setBookingId(violation.getBookingId());
        vo.setType(violation.getType());
        vo.setTypeText(ViolationType.textOf(violation.getType()));
        vo.setDeductScore(violation.getDeductScore());
        vo.setHappenTime(format(violation.getHappenTime()));
        vo.setReason(violation.getReason());
        vo.setRevoked(violation.getRevoked() != null && violation.getRevoked() == 1);
        vo.setRevokeTime(format(violation.getRevokeTime()));
        vo.setOperatorId(violation.getOperatorId());
        vo.setCreateTime(format(violation.getCreateTime()));

        if (violator != null) {
            vo.setStudentNo(violator.getStudentNo());
            vo.setUserName(violator.getNickname());
        }
        if (operator != null) {
            vo.setOperatorName(operator.getNickname());
        }
        if (booking != null) {
            vo.setBookingNo(booking.getBookingNo());
            vo.setBookingTime(format(booking.getStartTime()) + " - " + formatTime(booking.getEndTime()));
        }
        if (seat != null) {
            vo.setSeatNo(seat.getSeatNo());
        }
        if (room != null) {
            vo.setRoomName(room.getName());
        }
        return vo;
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : CommonConstants.DATE_TIME_FORMATTER.format(time);
    }

    /** 同日预约的结束时间省略日期。 */
    private static String formatTime(LocalDateTime time) {
        return time == null ? null : String.format("%02d:%02d", time.getHour(), time.getMinute());
    }
}
