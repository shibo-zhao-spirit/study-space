package com.studyspace.service;

import com.studyspace.dto.PageResult;
import com.studyspace.dto.RoomRequest;
import com.studyspace.vo.RoomVO;
import com.studyspace.dto.SeatBatchRequest;
import com.studyspace.dto.UpdateSeatRequest;
import com.studyspace.vo.SeatLayoutVO;
import com.studyspace.vo.SeatVO;
import com.studyspace.vo.RecommendedSeatVO;

import java.time.LocalDate;
import java.util.List;

public interface RoomService {

    PageResult<RoomVO> pageRooms(int page, int size, String status, String keyword);

    RoomVO getRoom(Long roomId);

    RoomVO createRoom(RoomRequest request);

    RoomVO updateRoom(Long roomId, RoomRequest request);

    void deleteRoom(Long roomId);

    SeatLayoutVO getSeatLayout(Long roomId);

    SeatLayoutVO generateSeats(Long roomId, SeatBatchRequest request);

    SeatVO updateSeat(Long seatId, UpdateSeatRequest request);

    List<SeatVO> listFreeSeats(Long roomId, LocalDate date, String startTime, String endTime, Long userId);

    List<RecommendedSeatVO> recommendSeats(Long roomId, LocalDate date, String startTime, String endTime, int limit, Long userId);
}
