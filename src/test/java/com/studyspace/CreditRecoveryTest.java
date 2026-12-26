package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.dto.ManualDeductRequest;
import com.studyspace.dto.UpdateProfileRequest;
import com.studyspace.entity.User;
import com.studyspace.enums.NotifyEvent;
import com.studyspace.mq.BookingNotifyMessage;
import com.studyspace.service.CreditService;
import com.studyspace.service.UserService;
import com.studyspace.service.ViolationService;
import com.studyspace.vo.CreditVO;
import com.studyspace.vo.UserVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;

class CreditRecoveryTest extends BookingTestData {
    @Autowired private CreditService creditService;
    @Autowired private ViolationService violationService;
    @Autowired private UserService userService;

    private final LocalDateTime now = LocalDateTime.of(2026, 12, 25, 12, 0);

    @Test
    void restoresAtExactDeadlineOnlyOnceAndNotifiesStudent() {
        setCredit(50, now);
        creditService.recoverIfExpired(userId, now.minusSeconds(1));
        assertEquals(50, userMapper.selectById(userId).getCreditScore());
        creditService.recoverIfExpired(userId, now);
        creditService.recoverIfExpired(userId, now.plusSeconds(1));

        assertRestored();
        BookingNotifyMessage message = singleMessage(NotifyEvent.CREDIT_CHANGED);
        assertEquals(userId, message.getUserId());
        assertEquals(60, message.getCreditScore());
        assertTrue(notificationService.handleEvent(message));
        assertFalse(notificationService.handleEvent(message));
        String text = jdbc.queryForObject("SELECT content FROM notification WHERE user_id = ? AND type = 'CREDIT'",
                String.class, userId);
        assertTrue(text.contains("60 分"));
        assertTrue(text.contains("禁约期已满"));
    }

    @Test
    void parallelCreditChecksOnlyRestoreOnce() throws Exception {
        setCredit(50, LocalDateTime.now().minusMinutes(1));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<CreditVO> first = pool.submit(() -> readCredit(ready, go));
            Future<CreditVO> second = pool.submit(() -> readCredit(ready, go));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            assertTrue(first.get(10, TimeUnit.SECONDS).getCanBook());
            assertEquals(60, second.get(10, TimeUnit.SECONDS).getCreditScore());
        } finally {
            go.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }

        assertNull(violationService.myCredit(userId).getBanUntil());
        assertRestored();
        assertEquals(userId, singleMessage(NotifyEvent.CREDIT_CHANGED).getUserId());
    }

    private CreditVO readCredit(CountDownLatch ready, CountDownLatch go) throws InterruptedException {
        ready.countDown();
        assertTrue(go.await(10, TimeUnit.SECONDS));
        return violationService.myCredit(userId);
    }

    @Test
    void activeBanBlocksCreditAndBooking() {
        LocalDateTime deadline = LocalDateTime.now().plusDays(1).withNano(0);
        setCredit(50, deadline);
        CreditVO credit = violationService.myCredit(userId);
        BusinessException failure = assertThrows(BusinessException.class,
                () -> bookingService.create(userId, request(seatId, start, start.plusHours(1))));

        assertFalse(credit.getCanBook());
        assertEquals(50, credit.getCreditScore());
        assertEquals(ResultCode.CREDIT_NOT_ENOUGH.getCode(), failure.getCode());
        assertEquals(deadline, userMapper.selectById(userId).getBanUntil());
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void doesNotRestoreWithoutDeadlineOrWhenAlreadyAboveLimit() {
        setCredit(50, null);
        creditService.recoverIfExpired(userId, now);
        assertEquals(50, userMapper.selectById(userId).getCreditScore());
        setCredit(80, now);
        creditService.recoverIfExpired(userId, now);
        assertEquals(80, userMapper.selectById(userId).getCreditScore());
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void firstBookingAfterExpirySucceeds() {
        setCredit(50, LocalDateTime.now().minusMinutes(1));
        var booking = bookingService.create(userId, request(seatId, start, start.plusHours(1)));
        assertNotNull(bookingMapper.selectById(booking.getId()));
        assertRestored();
        assertEquals(60, violationService.myCredit(userId).getCreditScore());
        assertEquals(userId, singleMessage(NotifyEvent.CREDIT_CHANGED).getUserId());
    }

    @Test
    void seatConflictDoesNotRollBackRecovery() {
        setCredit(50, LocalDateTime.now().minusHours(1));
        insertBooking(addStudent(), seatId, start, start.plusHours(1), "PENDING_CHECKIN");
        BusinessException failure = assertThrows(BusinessException.class,
                () -> bookingService.create(userId, request(seatId, start, start.plusHours(1))));

        assertEquals(ResultCode.SEAT_ALREADY_BOOKED.getCode(), failure.getCode());
        assertRestored();
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM booking WHERE user_id = ?", Integer.class, userId));
        assertEquals(userId, singleMessage(NotifyEvent.CREDIT_CHANGED).getUserId());
    }

    @Test
    void expiredCreditDoesNotEnableDisabledAccount() {
        setCredit(50, LocalDateTime.now().minusDays(1));
        jdbc.update("UPDATE user SET status = 0 WHERE id = ?", userId);
        BusinessException failure = assertThrows(BusinessException.class,
                () -> bookingService.create(userId, request(seatId, start, start.plusHours(1))));

        assertEquals(ResultCode.ACCOUNT_DISABLED.getCode(), failure.getCode());
        assertFalse(violationService.myCredit(userId).getCanBook());
        assertEquals(0, userMapper.selectById(userId).getStatus());
        assertRestored();
    }

    @Test
    void profileShowsEffectiveCreditWithoutWritingOrNotifying() {
        setCredit(50, LocalDateTime.now().minusDays(1));
        UpdateProfileRequest update = new UpdateProfileRequest();
        update.setNickname("新昵称");
        UserVO view = userService.updateProfile(userId, update);

        assertEquals(60, view.getCreditScore());
        assertNull(view.getBanUntil());
        User saved = userMapper.selectById(userId);
        assertEquals("新昵称", saved.getNickname());
        assertEquals(50, saved.getCreditScore());
        assertNotNull(saved.getBanUntil());
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void deductionAndRevocationEachStartWithEffectiveCredit() {
        setCredit(50, LocalDateTime.now().minusDays(1));
        ManualDeductRequest request = new ManualDeductRequest();
        request.setUserId(userId);
        request.setPoints(10);
        request.setReason("测试扣分");
        Long operator = addStudent();
        Long violation = violationService.manualDeduct(operator, request).getId();
        User charged = userMapper.selectById(userId);
        assertEquals(50, charged.getCreditScore());
        assertTrue(charged.getBanUntil().isAfter(LocalDateTime.now().plusDays(6)));

        setCredit(50, LocalDateTime.now().minusDays(1));
        violationService.revoke(violation, operator, "误扣");
        User refunded = userMapper.selectById(userId);
        assertEquals(70, refunded.getCreditScore());
        assertNull(refunded.getBanUntil());
    }

    private void setCredit(int score, LocalDateTime deadline) {
        jdbc.update("UPDATE user SET credit_score = ?, ban_until = ? WHERE id = ?", score, deadline, userId);
    }

    private void assertRestored() {
        User saved = userMapper.selectById(userId);
        assertEquals(60, saved.getCreditScore());
        assertNull(saved.getBanUntil());
    }
}
