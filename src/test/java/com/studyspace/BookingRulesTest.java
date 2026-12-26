package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.entity.Room;
import com.studyspace.service.BookingRules;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class BookingRulesTest {
    private final BookingRules rules = new BookingRules(null, 7, 60, 240, 3, 15);
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 25, 13, 56);
    private final LocalDateTime start = now.withHour(14).withMinute(0);
    private final Room room = new Room();

    @BeforeEach
    void openRoom() {
        room.setStatus("OPEN");
        room.setOpenTime(LocalTime.of(8, 0));
        room.setCloseTime(LocalTime.of(22, 0));
    }

    @Test
    void cancellationAtExactlyFifteenMinutesCostsCreditOnlyForStudent() {
        assertFalse(rules.hasCancelPenalty(start, start.minusMinutes(15).minusSeconds(1), false));
        assertTrue(rules.hasCancelPenalty(start, start.minusMinutes(15), false));
        assertFalse(rules.hasCancelPenalty(start, start.minusMinutes(10), true));
    }

    @Test
    void rejects59Minutes() {
        checkRejected(start, start.plusMinutes(59), ResultCode.BOOKING_DURATION_TOO_SHORT);
    }

    @Test
    void rejects241Minutes() {
        checkRejected(start, start.plusMinutes(241), ResultCode.BOOKING_DURATION_TOO_LONG);
    }

    @Test
    void rejectsOneSecondBeyondFourHours() {
        checkRejected(start, start.plusMinutes(240).plusSeconds(1), ResultCode.BOOKING_DURATION_TOO_LONG);
    }

    @Test
    void acceptsBothDurationLimits() {
        assertDoesNotThrow(() -> rules.checkBookingTime(room, start, start.plusMinutes(60), now));
        assertDoesNotThrow(() -> rules.checkBookingTime(room, start, start.plusMinutes(240), now));
    }

    @Test
    void rejectsEightDaysInAdvance() {
        LocalDateTime dayEight = start.plusDays(8);
        checkRejected(dayEight, dayEight.plusHours(1), ResultCode.BOOKING_DATE_OUT_OF_RANGE);
    }

    @Test
    void acceptsSeventhCalendarDayAndClosingTime() {
        LocalDateTime lastStart = start.plusDays(7).withHour(21);
        assertDoesNotThrow(() -> rules.checkBookingTime(room, lastStart, lastStart.plusHours(1), now));
    }

    @Test
    void acceptsThirtyMinutesInAdvance() {
        LocalDateTime inHalfHour = now.plusMinutes(30);
        assertDoesNotThrow(() -> rules.checkBookingTime(room, inHalfHour, inHalfHour.plusHours(1), now));
    }

    @Test
    void acceptsOneSecondInAdvanceButNotNow() {
        LocalDateTime future = now.plusSeconds(1);
        assertDoesNotThrow(() -> rules.checkBookingTime(room, future, future.plusHours(1), now));
        checkRejected(now, now.plusHours(1), ResultCode.BOOKING_TIME_PAST);
        checkRejected(now.minusSeconds(1), now.plusHours(1), ResultCode.BOOKING_TIME_PAST);
    }

    @Test
    void rejectsCrossDayReversedAndOutsideOpeningHours() {
        LocalDateTime tomorrow = start.plusDays(1);
        checkRejected(start, tomorrow, ResultCode.PARAM_ERROR);
        checkRejected(start, start.minusHours(1), ResultCode.BOOKING_TIME_INVALID);
        checkRejected(tomorrow.withHour(7), tomorrow.withHour(9), ResultCode.OUT_OF_OPEN_TIME);
        checkRejected(tomorrow.withHour(21), tomorrow.withHour(23), ResultCode.OUT_OF_OPEN_TIME);
    }

    private void checkRejected(LocalDateTime from, LocalDateTime to, ResultCode expected) {
        BusinessException error = assertThrows(BusinessException.class, () -> rules.checkBookingTime(room, from, to, now));
        assertEquals(expected.getCode(), error.getCode());
    }
}
