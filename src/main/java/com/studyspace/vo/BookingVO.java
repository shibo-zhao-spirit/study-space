package com.studyspace.vo;

import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.enums.BookingStatus;
import lombok.Data;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 服务端按身份、状态和当前时间计算可执行的操作。 */
@Data
public class BookingVO {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Long id;
    private String bookingNo;
    private Long userId;
    private String userName;
    private String userStudentNo;
    private Long seatId;
    private String seatNo;
    private String seatType;
    private Long roomId;
    private String roomName;
    private String building;
    private String startTime;
    private String endTime;
    private String status;
    private String statusText;
    /** 管理列表隐藏签到码。 */
    private String checkInCode;
    private String checkInTime;
    private String checkOutTime;
    /** 可以开始签到的时间 = 开始时间 - 15 分钟 */
    private String checkInWindowStart;
    /** 签到截止时间 = 开始时间 + 15 分钟，前端可以显示倒计时 */
    private String checkInDeadline;
    private String cancelReason;
    /** 现在能不能签到（本人在签到窗口内、且状态是待签到） */
    private boolean canCheckIn;
    /** 现在能不能签退（本人、状态是使用中） */
    private boolean canCheckOut;
    /** 现在能不能取消（本人或管理员、状态待签到、还没到开始时间） */
    private boolean canCancel;
    /** 学生在开始前 15 分钟内取消会扣分，含 15 分钟，管理员代取消免扣。 */
    private boolean cancelPenalty;
    /** 本次取消实际扣了多少分，0 表示没扣；只在取消接口的返回里有值 */
    private Integer penaltyPoints;
    /** 按完整分钟计算迟到，未满一分钟不计。 */
    private boolean lateCheckIn;
    /** 迟到多少分钟，没迟到就是 0 */
    private int lateMinutes;
    /** 是不是提前签退（实际签退时间早于预约结束时间，座位会提前释放） */
    private boolean earlyCheckOut;
    /** 实际使用时长（分钟）：签到时间到签退时间，使用中则算到现在 */
    private Integer usedMinutes;
    private String createTime;

    public static BookingVO from(Booking booking, Seat seat, Room room, User owner) {
        BookingVO vo = new BookingVO();
        vo.setId(booking.getId());
        vo.setBookingNo(booking.getBookingNo());
        vo.setUserId(booking.getUserId());
        vo.setSeatId(booking.getSeatId());
        vo.setStartTime(format(booking.getStartTime()));
        vo.setEndTime(format(booking.getEndTime()));
        vo.setStatus(booking.getStatus());
        vo.setStatusText(BookingStatus.textOf(booking.getStatus()));
        vo.setCheckInCode(booking.getCheckInCode());
        vo.setCheckInTime(format(booking.getCheckInTime()));
        vo.setCheckOutTime(format(booking.getCheckOutTime()));
        vo.setCancelReason(booking.getCancelReason());
        vo.setCreateTime(format(booking.getCreateTime()));

        if (owner != null) {
            vo.setUserName(owner.getNickname());
            vo.setUserStudentNo(owner.getStudentNo());
        }
        if (seat != null) {
            vo.setSeatNo(seat.getSeatNo());
            vo.setSeatType(seat.getSeatType());
        }
        if (room != null) {
            vo.setRoomId(room.getId());
            vo.setRoomName(room.getName());
            vo.setBuilding(room.getBuilding());
        }
        return vo;
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : FORMATTER.format(time);
    }
}
