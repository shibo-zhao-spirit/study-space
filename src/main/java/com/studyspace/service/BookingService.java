package com.studyspace.service;

import com.studyspace.vo.BookingVO;
import com.studyspace.dto.CreateBookingRequest;
import com.studyspace.dto.PageResult;

import java.time.LocalDate;

public interface BookingService {

    BookingVO create(Long userId, CreateBookingRequest request);

    PageResult<BookingVO> pageMine(Long userId, int page, int size, String status);

    PageResult<BookingVO> pageAll(int page, int size, LocalDate date, String status, String keyword);

    BookingVO detail(Long bookingId, Long viewerId, boolean admin);

    BookingVO cancel(Long bookingId, Long operatorId, boolean admin, String reason);
}
