package com.studyspace.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.constants.BookingConstants;
import com.studyspace.constants.CommonConstants;
import com.studyspace.constants.UserConstants;
import com.studyspace.vo.BookingVO;
import com.studyspace.dto.CreateBookingRequest;
import com.studyspace.dto.PageResult;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.entity.User;
import com.studyspace.enums.BookingStatus;
import com.studyspace.enums.ViolationType;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.mapper.UserMapper;
import com.studyspace.mq.NotifyMessages;
import com.studyspace.mq.NotifyProducer;
import com.studyspace.service.CreditService;
import com.studyspace.service.BookingRules;
import com.studyspace.service.BookingService;
import com.studyspace.service.ViolationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingMapper bookingMapper;
    private final SeatMapper seatMapper;
    private final RoomMapper roomMapper;
    private final UserMapper userMapper;
    /** 违约扣分、写违约记录都由违约模块负责，预约模块只负责"通知它扣一次" */
    private final ViolationService violationService;
    /** 预约成功 / 取消都要给学生发一条站内通知，由它投递到 MQ */
    private final NotifyProducer notifyProducer;

    private final CreditService creditService;
    private final BookingCreationService bookingCreation;

    private final BookingRules bookingRules;
    /** 签到窗口：开始前多少分钟开放签到 */
    @Value("${booking.check-in-early-minutes:15}")
    private int checkInEarlyMinutes;
    /** 签到窗口：开始后多少分钟截止签到 */
    @Value("${booking.check-in-late-minutes:15}")
    private int checkInLateMinutes;

    @Override
    public BookingVO create(Long userId, CreateBookingRequest request) {
        if (userId == null || request == null || request.getSeatId() == null
                || request.getStartTime() == null || request.getEndTime() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户、座位和预约起止时间不能为空");
        }
        // 先单独提交信用恢复。后续即使座位已被抢走，解禁和恢复通知也会保留。
        creditService.recoverIfExpired(userId, LocalDateTime.now());
        Booking booking = bookingCreation.create(userId, request);
        return assemble(List.of(booking), userId, false).get(0);
    }

    // ------------------------------------------------------------------
    // 查询（A-15 / A-16）
    // ------------------------------------------------------------------

    @Override
    public PageResult<BookingVO> pageMine(Long userId, int page, int size, String status) {
        LambdaQueryWrapper<Booking> query = new LambdaQueryWrapper<Booking>().eq(Booking::getUserId, userId);
        return pageBookings(query, page, size, status, userId, false);
    }

    @Override
    public PageResult<BookingVO> pageAll(int page, int size, LocalDate date, String status, String keyword) {
        LambdaQueryWrapper<Booking> query = new LambdaQueryWrapper<>();
        if (date != null) {
            query.ge(Booking::getStartTime, date.atStartOfDay())
                    .lt(Booking::getStartTime, date.plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(keyword)) {
            List<Long> ids = userMapper.findIdsByKeyword(keyword.trim());
            if (ids.isEmpty()) {
                return PageResult.empty(Math.max(1, page), Math.min(Math.max(1, size), CommonConstants.MAX_PAGE_SIZE));
            }
            query.in(Booking::getUserId, ids);
        }
        return pageBookings(query, page, size, status, null, true);
    }

    private PageResult<BookingVO> pageBookings(LambdaQueryWrapper<Booking> wrapper, int page, int size,
                                               String status, Long viewerId, boolean admin) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), CommonConstants.MAX_PAGE_SIZE);

        wrapper.eq(StringUtils.hasText(status), Booking::getStatus, status)
                .orderByDesc(Booking::getCreateTime)
                .orderByDesc(Booking::getId);

        Long total = bookingMapper.selectCount(wrapper);
        if (total == null || total == 0) {
            return PageResult.empty(safePage, safeSize);
        }

        // 与资源模块一致：没引分页插件，用 LIMIT 手动分页，两个数字都是后端算的 int
        wrapper.last("LIMIT " + (long) (safePage - 1) * safeSize + ", " + safeSize);
        List<Booking> bookings = bookingMapper.selectList(wrapper);
        List<BookingVO> list = assemble(bookings, viewerId, admin);
        if (admin) {
            for (BookingVO item : list) item.setCheckInCode(null);
        }
        return new PageResult<>(total, safePage, safeSize, list);
    }

    @Override
    public BookingVO detail(Long bookingId, Long viewerId, boolean admin) {
        Booking booking = requireBooking(bookingId);
        if (!admin && !booking.getUserId().equals(viewerId)) {
            // 不是本人也不是管理员：不能返回别人的预约（需求说明 V-03 越权测试）
            throw new BusinessException(ResultCode.FORBIDDEN);
        }
        return assemble(List.of(booking), viewerId, admin).get(0);
    }

    // ------------------------------------------------------------------
    // 取消（A-17）
    // ------------------------------------------------------------------

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingVO cancel(Long bookingId, Long operatorId, boolean admin, String reason) {
        Booking booking = requireBooking(bookingId);
        if (!admin && !booking.getUserId().equals(operatorId)) {
            throw new BusinessException(ResultCode.FORBIDDEN);
        }
        assertCanTransit(booking, BookingStatus.CANCELLED, "取消");

        // 临近开始时取消要扣分，和签到一样先锁学生，再更新预约状态。
        if (!admin) {
            userMapper.selectByIdForUpdate(booking.getUserId());
        }
        LocalDateTime now = LocalDateTime.now();
        if (!now.isBefore(booking.getStartTime())) {
            // 已经到点了就别取消了，让他去签到；否则会出现"开始后又免费取消"的漏洞
            throw new BusinessException(ResultCode.BOOKING_ALREADY_STARTED);
        }

        // 开始前 cancel-free-minutes 以外免费取消；以内算违约；管理员代取消不扣学生分
        boolean penalty = bookingRules.hasCancelPenalty(booking.getStartTime(), now, admin);

        String finalReason = StringUtils.hasText(reason) ? reason.trim() : "";
        if (admin) {
            finalReason = finalReason.isEmpty() ? "管理员代取消" : "管理员代取消：" + finalReason;
        } else if (finalReason.isEmpty()) {
            finalReason = "用户主动取消";
        }
        finalReason = truncate(finalReason);
        if (bookingMapper.markCancelled(bookingId, finalReason) == 0) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED, "预约状态已变化，请刷新后重试");
        }

        // 扣多少分、扣完要不要禁约，规则全在违约模块里，这里只负责"通知它记一次"。
        // 返回值是本次实际扣的分，直接回给前端做提示，不会出现"提示扣 10 分、实际扣 20 分"。
        int penaltyPoints = penalty
                ? violationService.recordBookingViolation(booking.getUserId(), bookingId, ViolationType.LATE_CANCEL)
                : 0;

        BookingVO vo = assemble(List.of(requireBooking(bookingId)), operatorId, admin).get(0);
        vo.setPenaltyPoints(penaltyPoints);
        log.info("取消预约：bookingId={}, 操作人={}, 是否扣分={}, 扣分={}",
                bookingId, operatorId, penalty, penaltyPoints);

        // 取消通知：为了拼出「图书馆三楼自习室 A02」这种座位名，补两次主键查询；
        // 扣过分的话再读一次用户，把扣完之后的信用分一起告诉学生（没扣分就不用查）
        Seat seat = seatMapper.selectById(booking.getSeatId());
        Room room = seat == null ? null : roomMapper.selectById(seat.getRoomId());
        Integer creditAfter = penaltyPoints > 0 ? currentCredit(booking.getUserId()) : null;
        notifyProducer.publishAfterCommit(NotifyMessages.cancelled(
                booking, seat, room, finalReason, penaltyPoints, creditAfter));

        return vo;
    }

    // ------------------------------------------------------------------
    // 私有方法
    // ------------------------------------------------------------------

    private Booking requireBooking(Long bookingId) {
        Booking booking = bookingMapper.selectById(bookingId);
        if (booking == null) {
            throw new BusinessException(ResultCode.BOOKING_NOT_FOUND);
        }
        return booking;
    }

    /** 状态流转统一入口：先查枚举规则，再让 UPDATE 语句带原状态兜底 */
    private void assertCanTransit(Booking booking, BookingStatus target, String action) {
        BookingStatus current = BookingStatus.of(booking.getStatus());
        if (current == null || !current.canTransitTo(target)) {
            throw new BusinessException(ResultCode.BOOKING_STATUS_NOT_ALLOWED,
                    "当前预约状态为「" + BookingStatus.textOf(booking.getStatus()) + "」，不能" + action);
        }
    }

    /**
     * 批量组装 VO：先一次性把座位、自习室、用户查出来，避免每条预约查三次（N+1 查询）
     */
    private List<BookingVO> assemble(List<Booking> bookings, Long viewerId, boolean admin) {
        if (bookings == null || bookings.isEmpty()) {
            return List.of();
        }
        Set<Long> seatIds = bookings.stream().map(Booking::getSeatId).collect(Collectors.toSet());
        Map<Long, Seat> seatMap = seatIds.isEmpty() ? Map.of()
                : seatMapper.selectBatchIds(seatIds).stream().collect(Collectors.toMap(Seat::getId, s -> s));

        Set<Long> roomIds = seatMap.values().stream().map(Seat::getRoomId).collect(Collectors.toSet());
        Map<Long, Room> roomMap = roomIds.isEmpty() ? Map.of()
                : roomMapper.selectBatchIds(roomIds).stream().collect(Collectors.toMap(Room::getId, r -> r));

        Set<Long> userIds = bookings.stream().map(Booking::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(User::getId, u -> u));

        LocalDateTime now = LocalDateTime.now();
        return bookings.stream().map(booking -> {
            Seat seat = seatMap.get(booking.getSeatId());
            Room room = seat == null ? null : roomMap.get(seat.getRoomId());
            BookingVO vo = BookingVO.from(booking, seat, room, userMap.get(booking.getUserId()));
            fillActions(vo, booking, now, viewerId, admin);
            return vo;
        }).toList();
    }

    /** 计算前端要用的"能不能签到 / 能不能签退 / 迟到了几分钟 / 实际用了多久" */
    private void fillActions(BookingVO vo, Booking booking, LocalDateTime now, Long viewerId, boolean admin) {
        boolean owner = booking.getUserId().equals(viewerId);
        boolean pending = BookingStatus.PENDING_CHECKIN.name().equals(booking.getStatus());
        boolean using = BookingStatus.CHECKED_IN.name().equals(booking.getStatus());
        LocalDateTime earliest = booking.getStartTime().minusMinutes(checkInEarlyMinutes);
        LocalDateTime latest = booking.getStartTime().plusMinutes(checkInLateMinutes);

        vo.setCheckInWindowStart(fmt(earliest));
        vo.setCheckInDeadline(fmt(latest));
        vo.setCanCheckIn(owner && pending && !now.isBefore(earliest) && !now.isAfter(latest));
        vo.setCanCheckOut(owner && using);
        vo.setCanCancel((owner || admin) && pending && now.isBefore(booking.getStartTime()));
        vo.setCancelPenalty(vo.isCanCancel() && bookingRules.hasCancelPenalty(booking.getStartTime(), now, admin));

        // 迟到判断和实际使用时长都用数据库里的真实时间算，不让前端自己算（前端拿的是手机时间）
        LocalDateTime checkIn = booking.getCheckInTime();
        LocalDateTime checkOut = booking.getCheckOutTime();
        if (checkIn != null) {
            long late = Duration.between(booking.getStartTime(), checkIn).toMinutes();
            vo.setLateCheckIn(late > 0);
            vo.setLateMinutes((int) Math.max(late, 0));
            // 还没签退时按"现在"算，正在使用中也能显示"已使用 42 分钟"
            LocalDateTime endPoint = checkOut != null ? checkOut : (now.isAfter(checkIn) ? now : checkIn);
            vo.setUsedMinutes((int) Math.max(Duration.between(checkIn, endPoint).toMinutes(), 0));
        }
        if (checkOut != null) {
            vo.setEarlyCheckOut(checkOut.isBefore(booking.getEndTime()));
        }

        if (!owner && !admin) {
            vo.setCheckInCode(null);
        }
    }

    private int creditOf(User user) {
        return user.getCreditScore() == null ? UserConstants.DEFAULT_CREDIT_SCORE : user.getCreditScore();
    }

    /** 读一次用户当前信用分，用户已被删掉时返回 null（通知里就不写具体分数了） */
    private Integer currentCredit(Long userId) {
        User user = userMapper.selectById(userId);
        return user == null ? null : creditOf(user);
    }

    private String truncate(String text) {
        return text.length() <= BookingConstants.MAX_REASON_LENGTH ? text : text.substring(0, BookingConstants.MAX_REASON_LENGTH);
    }

    private String fmt(LocalDateTime time) {
        return time == null ? null : CommonConstants.DATE_TIME_FORMATTER.format(time);
    }
}
