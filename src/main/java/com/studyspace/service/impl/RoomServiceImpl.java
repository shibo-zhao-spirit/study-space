package com.studyspace.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.constants.BookingConstants;
import com.studyspace.constants.CommonConstants;
import com.studyspace.constants.RoomConstants;
import com.studyspace.dto.PageResult;
import com.studyspace.dto.RoomRequest;
import com.studyspace.vo.RoomVO;
import com.studyspace.dto.SeatBatchRequest;
import com.studyspace.dto.UpdateSeatRequest;
import com.studyspace.vo.SeatLayoutVO;
import com.studyspace.dto.SeatOccupancy;
import com.studyspace.dto.SeatTypeCount;
import com.studyspace.service.SeatScoreCalculator;
import java.time.Duration;
import com.studyspace.vo.SeatVO;
import com.studyspace.vo.RecommendedSeatVO;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.mapper.RoomMapper;
import com.studyspace.mapper.SeatMapper;
import com.studyspace.service.BookingRules;
import com.studyspace.service.RoomService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoomServiceImpl implements RoomService {

    private final RoomMapper roomMapper;
    private final SeatMapper seatMapper;
    private final BookingMapper bookingMapper;
    private final BookingRules bookingRules;

    @Override
    public PageResult<RoomVO> pageRooms(int page, int size, String status, String keyword) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), CommonConstants.MAX_PAGE_SIZE);
        String key = StringUtils.hasText(keyword) ? keyword.trim() : null;

        LambdaQueryWrapper<Room> wrapper = new LambdaQueryWrapper<Room>()
                .eq(StringUtils.hasText(status), Room::getStatus, status)
                .and(key != null, w -> w.like(Room::getName, key).or().like(Room::getBuilding, key))
                .orderByAsc(Room::getId);

        long total = roomMapper.selectCount(wrapper);
        if (total == 0) {
            return PageResult.empty(safePage, safeSize);
        }
        wrapper.last("LIMIT " + (long) (safePage - 1) * safeSize + ", " + safeSize);
        List<RoomVO> list = roomMapper.selectList(wrapper).stream().map(RoomVO::from).toList();
        return new PageResult<>(total, safePage, safeSize, list);
    }

    @Override
    public RoomVO getRoom(Long roomId) {
        return RoomVO.from(requireRoom(roomId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomVO createRoom(RoomRequest request) {
        checkTimeRange(request);
        checkNameUnique(request.getName().trim(), request.getBuilding().trim(), null);

        Room room = new Room();
        fill(room, request);
        room.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus() : RoomConstants.ROOM_STATUS_OPEN);
        room.setSeatCount(0);
        roomMapper.insert(room);

        log.info("新增自习室：id={}, name={}", room.getId(), room.getName());
        return RoomVO.from(room);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RoomVO updateRoom(Long roomId, RoomRequest request) {
        checkTimeRange(request);
        Room room = lockRoomAndSeats(roomId);
        checkRoomChange(room, request);
        checkNameUnique(request.getName().trim(), request.getBuilding().trim(), roomId);

        fill(room, request);
        if (StringUtils.hasText(request.getStatus())) {
            room.setStatus(request.getStatus());
        }
        roomMapper.updateById(room);

        log.info("修改自习室：id={}, name={}", room.getId(), room.getName());
        return RoomVO.from(requireRoom(roomId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRoom(Long roomId) {
        Room room = lockRoomAndSeats(roomId);

        // 有效预约仍需使用本室，删除会使学生无法签到。
        if (bookingMapper.countActiveByRoom(roomId) > 0) {
            throw new BusinessException(ResultCode.ROOM_HAS_ACTIVE_BOOKING);
        }

        roomMapper.deleteById(roomId);
        seatMapper.delete(new LambdaQueryWrapper<Seat>().eq(Seat::getRoomId, roomId));

        log.info("删除自习室（逻辑删除）：id={}, name={}", roomId, room.getName());
    }

    @Override
    public SeatLayoutVO getSeatLayout(Long roomId) {
        Room room = requireRoom(roomId);
        List<Seat> seats = seatMapper.selectList(new LambdaQueryWrapper<Seat>()
                .eq(Seat::getRoomId, roomId)
                .orderByAsc(Seat::getRowNo)
                .orderByAsc(Seat::getColNo));

        // 学生可能提前签到，当前布局要从签到成功时就显示使用中。
        Map<Long, String> occupancy = occupancyMap(bookingMapper.selectCurrentOccupancy(roomId, LocalDateTime.now()));

        List<SeatVO> seatVos = seats.stream()
                .map(seat -> SeatVO.from(seat, resolveStatus(seat, occupancy)))
                .toList();

        SeatLayoutVO layout = new SeatLayoutVO();
        layout.setRoomId(room.getId());
        layout.setRoomName(room.getName());
        layout.setRowCount(seats.stream().mapToInt(Seat::getRowNo).max().orElse(0));
        layout.setColCount(seats.stream().mapToInt(Seat::getColNo).max().orElse(0));
        layout.setSeatCount(seats.size());
        layout.setSeats(seatVos);
        return layout;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeatLayoutVO generateSeats(Long roomId, SeatBatchRequest request) {
        Room room = lockRoomAndSeats(roomId);
        int rows = request.getRows();
        int cols = request.getCols();

        long existing = seatMapper.selectCount(new LambdaQueryWrapper<Seat>().eq(Seat::getRoomId, roomId));
        if (existing > 0) {
            // 保留有历史预约的座位，避免预约丢失关联信息。
            if (bookingMapper.countAllByRoom(roomId) > 0) {
                throw new BusinessException(ResultCode.ROOM_SEAT_LOCKED);
            }
            log.info("自习室 {} 原有 {} 个座位且无预约记录，重新生成", roomId, existing);
            seatMapper.physicalDeleteByRoomId(roomId);
        }

        List<Seat> seats = new ArrayList<>(rows * cols);
        for (int r = 1; r <= rows; r++) {
            for (int c = 1; c <= cols; c++) {
                Seat seat = new Seat();
                seat.setRoomId(roomId);
                // 与 init.sql 同一套编号规则：行转字母 + 两位列号，如 A01
                seat.setSeatNo(String.valueOf((char) ('A' + r - 1)) + String.format("%02d", c));
                seat.setRowNo(r);
                seat.setColNo(c);
                seat.setSeatType(seatType(c, cols));
                seat.setStatus(RoomConstants.SEAT_STATUS_FREE);
                seats.add(seat);
            }
        }
        seats.forEach(seatMapper::insert);

        // 列表直接读取座位总数，避免逐室统计。
        room.setSeatCount(seats.size());
        roomMapper.updateById(room);

        log.info("自习室 {} 生成座位完成：{} 行 × {} 列 = {} 个", roomId, rows, cols, seats.size());
        return getSeatLayout(roomId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeatVO updateSeat(Long seatId, UpdateSeatRequest request) {
        if (request.getSeatType() == null && request.getStatus() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请选择座位类型或启停状态");
        }
        Seat seat = seatMapper.selectByIdForUpdate(seatId);
        if (seat == null) {
            throw new BusinessException(ResultCode.SEAT_NOT_FOUND);
        }
        if (RoomConstants.SEAT_STATUS_DISABLED.equals(request.getStatus())
                && bookingMapper.countActiveBySeat(seatId) > 0) {
            throw new BusinessException(ResultCode.SEAT_HAS_ACTIVE_BOOKING);
        }
        if (request.getSeatType() != null) {
            seat.setSeatType(request.getSeatType());
        }
        if (request.getStatus() != null) {
            seat.setStatus(request.getStatus());
        }
        seatMapper.updateById(seat);
        LocalDateTime now = LocalDateTime.now();
        return SeatVO.from(seat, resolveStatus(seat, occupancyMap(bookingMapper.selectCurrentOccupancy(seat.getRoomId(), now))));
    }

    @Override
    public List<SeatVO> listFreeSeats(Long roomId, LocalDate date, String startTime, String endTime, Long userId) {
        Room room = requireRoom(roomId);
        LocalDateTime start = LocalDateTime.of(date, parseTime(startTime));
        LocalDateTime end = LocalDateTime.of(date, parseTime(endTime));
        bookingRules.checkBookingTime(room, start, end, LocalDateTime.now());
        bookingRules.checkDailyLimit(userId, date);

        List<Seat> seats = seatMapper.selectList(new LambdaQueryWrapper<Seat>()
                .eq(Seat::getRoomId, roomId)
                .ne(Seat::getStatus, RoomConstants.SEAT_STATUS_DISABLED)
                .orderByAsc(Seat::getRowNo)
                .orderByAsc(Seat::getColNo));

        Map<Long, String> occupancy = occupancyMap(bookingMapper.selectOccupancy(roomId, start, end));
        return seats.stream()
                .filter(seat -> !occupancy.containsKey(seat.getId()))
                .map(seat -> SeatVO.from(seat, RoomConstants.SEAT_STATUS_FREE))
                .toList();
    }

    @Override
    public List<RecommendedSeatVO> recommendSeats(Long roomId, LocalDate date, String startTime, String endTime, int limit, Long userId) {
        Room room = requireRoom(roomId);
        LocalDateTime start = date.atTime(parseTime(startTime));
        LocalDateTime end = date.atTime(parseTime(endTime));
        LocalDateTime now = LocalDateTime.now();
        bookingRules.checkBookingTime(room, start, end, now);
        bookingRules.checkDailyLimit(userId, date);

        List<Seat> seats = seatMapper.selectList(new LambdaQueryWrapper<Seat>()
                .eq(Seat::getRoomId, roomId)
                .ne(Seat::getStatus, RoomConstants.SEAT_STATUS_DISABLED));
        Map<String, Long> counts = new HashMap<>();
        long total = 0;
        for (SeatTypeCount history : bookingMapper.countSeatTypes(userId)) {
            counts.put(history.getSeatType(), history.getBookingCount());
            total += history.getBookingCount();
        }
        Map<Long, List<Booking>> schedule = new HashMap<>();
        for (Booking booking : bookingMapper.selectRoomDay(roomId, date.atStartOfDay(), date.plusDays(1).atStartOfDay())) {
            schedule.computeIfAbsent(booking.getSeatId(), key -> new ArrayList<>()).add(booking);
        }

        List<RecommendedSeatVO> results = new ArrayList<>();
        for (Seat seat : seats) {
            List<Booking> bookings = schedule.getOrDefault(seat.getId(), List.of());
            RecommendedSeatVO candidate = scoreAvailableSeat(seat, bookings, room, start, end, now,
                    counts.getOrDefault(seat.getSeatType(), 0L), total);
            if (candidate != null) results.add(candidate);
        }
        results.sort(RecommendedSeatVO::compareScores);
        return results.subList(0, Math.min(results.size(), Math.min(limit, 5)));
    }

    private RecommendedSeatVO scoreAvailableSeat(Seat seat, List<Booking> bookings, Room room,
                                                 LocalDateTime start, LocalDateTime end, LocalDateTime now,
                                                 long count, long total) {
        LocalDateTime previousEnd = null;
        LocalDateTime nextStart = null;
        for (Booking booking : bookings) {
            // 首尾相接仍可预约，只排除真正重叠的时段。
            if (booking.getStartTime().isBefore(end) && booking.getEndTime().isAfter(start)) return null;
            if (!booking.getEndTime().isAfter(start)) {
                if (previousEnd == null || booking.getEndTime().isAfter(previousEnd)) previousEnd = booking.getEndTime();
            } else if (nextStart == null || booking.getStartTime().isBefore(nextStart)) {
                nextStart = booking.getStartTime();
            }
        }
        LocalDateTime open = start.toLocalDate().atTime(room.getOpenTime());
        LocalDateTime close = start.toLocalDate().atTime(room.getCloseTime());
        Duration left = SeatScoreCalculator.leftGap(open, previousEnd, start, now);
        Duration right = Duration.between(end, nextStart == null ? close : nextStart);
        int timeScore = SeatScoreCalculator.calculateTimeScore(left, right, bookingRules.getMinDurationMinutes());
        double preferenceScore = SeatScoreCalculator.calculatePreferenceScore(count, total);
        RecommendedSeatVO result = new RecommendedSeatVO();
        result.setId(seat.getId());
        result.setSeatNo(seat.getSeatNo());
        result.setSeatType(seat.getSeatType());
        result.setRowNo(seat.getRowNo());
        result.setColNo(seat.getColNo());
        result.setPreferenceScore(preferenceScore);
        result.setTimeScore(timeScore);
        result.setScore(SeatScoreCalculator.calculateTotalScore(preferenceScore, timeScore,
                SeatScoreCalculator.DEFAULT_PREFERENCE_WEIGHT));
        result.setReasons(reasons(seat.getSeatType(), count, total, timeScore,
                start.equals(previousEnd), end.equals(nextStart)));
        return result;
    }

    private List<String> reasons(String type, long count, long total, int timeScore,
                                 boolean followsPrevious, boolean beforeNext) {
        List<String> reasons = new ArrayList<>();
        if (count > 0) {
            String name = switch (type) {
                case RoomConstants.SEAT_TYPE_WINDOW -> "靠窗座";
                case RoomConstants.SEAT_TYPE_POWER -> "插座座位";
                default -> "普通座";
            };
            reasons.add("历史 " + total + " 次中有 " + count + " 次选" + name);
        }
        if (followsPrevious) reasons.add("与前一段预约连续");
        if (beforeNext) reasons.add("与后一段预约连续");
        if (timeScore == 20) reasons.add("两侧均有短空档");
        else if (timeScore == 40) reasons.add("一侧有短空档");
        else if (timeScore == 100) reasons.add("恰好填满可用时段");
        else if (timeScore == 80) reasons.add("一侧空档可再预约");
        else reasons.add("两侧空档均可再预约");
        return reasons;
    }

    private Room lockRoomAndSeats(Long roomId) {
        Room room = roomMapper.selectByIdForUpdate(roomId);
        if (room == null) {
            throw new BusinessException(ResultCode.ROOM_NOT_FOUND);
        }
        // 下单只锁目标座位，整室变更要先锁住本室全部座位，再读取预约。
        seatMapper.lockRoomSeats(roomId);
        return room;
    }

    private void checkRoomChange(Room room, RoomRequest request) {
        String status = request.getStatus() == null ? room.getStatus() : request.getStatus();
        if (!RoomConstants.ROOM_STATUS_OPEN.equals(status) && bookingMapper.countActiveByRoom(room.getId()) > 0) {
            throw new BusinessException(ResultCode.ROOM_HAS_ACTIVE_BOOKING);
        }
        LocalTime open = request.getOpenTime();
        LocalTime close = request.getCloseTime();
        boolean shortened = open.isAfter(room.getOpenTime()) || close.isBefore(room.getCloseTime());
        if (shortened && bookingMapper.countOutsideHours(room.getId(), open, close) > 0) {
            throw new BusinessException(ResultCode.ROOM_HOURS_CONFLICT);
        }
    }

    private Room requireRoom(Long roomId) {
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            throw new BusinessException(ResultCode.ROOM_NOT_FOUND);
        }
        return room;
    }

    private void fill(Room room, RoomRequest request) {
        room.setName(request.getName().trim());
        room.setBuilding(request.getBuilding().trim());
        room.setFloor(request.getFloor());
        room.setOpenTime(request.getOpenTime());
        room.setCloseTime(request.getCloseTime());
        room.setDescription(StringUtils.hasText(request.getDescription()) ? request.getDescription().trim() : null);
    }

    private void checkTimeRange(RoomRequest request) {
        if (!request.getOpenTime().isBefore(request.getCloseTime())) {
            throw new BusinessException(ResultCode.ROOM_TIME_INVALID);
        }
    }

    /** 同楼栋下的房间重名会让学生难以区分。 */
    private void checkNameUnique(String name, String building, Long excludeId) {
        Long count = roomMapper.selectCount(new LambdaQueryWrapper<Room>()
                .eq(Room::getName, name)
                .eq(Room::getBuilding, building)
                .ne(excludeId != null, Room::getId, excludeId));
        if (count != null && count > 0) {
            throw new BusinessException(ResultCode.ROOM_NAME_EXISTS);
        }
    }

    /** 批量生成时首列靠窗，多列时末列带插座。 */
    private String seatType(int col, int cols) {
        if (col == 1) {
            return RoomConstants.SEAT_TYPE_WINDOW;
        }
        return col == cols ? RoomConstants.SEAT_TYPE_POWER : RoomConstants.SEAT_TYPE_NORMAL;
    }

    /** 同座有多条记录时优先显示使用中。 */
    private Map<Long, String> occupancyMap(List<SeatOccupancy> records) {
        Map<Long, String> map = new HashMap<>();
        for (SeatOccupancy item : records) {
            String old = map.get(item.getSeatId());
            if (old == null || BookingConstants.STATUS_CHECKED_IN.equals(item.getStatus())) {
                map.put(item.getSeatId(), item.getStatus());
            }
        }
        return map;
    }

    private String resolveStatus(Seat seat, Map<Long, String> occupancy) {
        if (RoomConstants.SEAT_STATUS_DISABLED.equals(seat.getStatus())) {
            return RoomConstants.SEAT_STATUS_DISABLED;
        }
        String bookingStatus = occupancy.get(seat.getId());
        if (BookingConstants.STATUS_CHECKED_IN.equals(bookingStatus)) {
            return RoomConstants.SEAT_STATUS_IN_USE;
        }
        return BookingConstants.STATUS_PENDING_CHECKIN.equals(bookingStatus)
                ? RoomConstants.SEAT_STATUS_BOOKED
                : RoomConstants.SEAT_STATUS_FREE;
    }

    /** 兼容 "10:00" 和 "10:00:00" 两种写法 */
    private LocalTime parseTime(String text) {
        if (!StringUtils.hasText(text)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "时间不能为空，格式为 HH:mm");
        }
        try {
            String value = text.trim();
            return LocalTime.parse(value.length() == 5 ? value + ":00" : value);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "时间格式应为 HH:mm");
        }
    }
}
