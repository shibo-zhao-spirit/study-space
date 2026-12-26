package com.studyspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyspace.common.ResultCode;
import com.studyspace.dto.LoginRequest;
import com.studyspace.entity.Booking;
import com.studyspace.enums.NotifyEvent;
import com.studyspace.mq.BookingNotifyMessage;
import com.studyspace.security.LoginSessionStore;
import com.studyspace.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminHttpTest extends BookingTestData {
    @Autowired private MockMvc mvc;
    @Autowired private UserService userService;
    @Autowired private LoginSessionStore sessions;
    @Autowired private PasswordEncoder encoder;
    @Autowired private ObjectMapper json;
    private Long adminId;
    private String admin;
    private String student;
    private String studentNo;
    private final String password = "TestOnly2026";

    @BeforeEach
    void signIn() {
        adminId = addAdmin();
        jdbc.update("UPDATE user SET password = ? WHERE id IN (?, ?)", encoder.encode(password), adminId, userId);
        studentNo = userMapper.selectById(userId).getStudentNo();
        admin = tokenFor(userMapper.selectById(adminId).getStudentNo());
        student = tokenFor(studentNo);
    }

    @AfterEach
    void signOut() {
        if (adminId != null) sessions.destroyByUserId(adminId);
        if (userId != null) sessions.destroyByUserId(userId);
    }

    @Test
    void adminEndpointsRequireLoginAndAdminRole() throws Exception {
        assertProtected(get("/api/admin/statistics"));
        assertProtected(get("/api/admin/bookings"));
        assertProtected(get("/api/admin/users"));
        assertProtected(get("/api/admin/users/{id}/credit", userId));
        assertProtected(put("/api/admin/users/{id}/status", userId));
        assertProtected(put("/api/admin/seats/{id}", seatId));
        assertProtected(post("/api/rooms"));
        assertProtected(put("/api/rooms/{id}", roomId));
        assertProtected(delete("/api/rooms/{id}", roomId));
        assertProtected(post("/api/rooms/{id}/seats/batch", roomId));
        assertProtected(get("/api/violations"));
        assertProtected(post("/api/violations/manual"));
        assertProtected(post("/api/violations/1/revoke"));
        mvc.perform(get("/api/rooms/{id}/seats", roomId).header("Authorization", student))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void disablingRevokesSessionAndReenablingRequiresFreshLogin() throws Exception {
        changeStatus(userId, 0, 0);
        assertEquals(0, userMapper.selectById(userId).getStatus());
        assertFalse(sessions.isOnline(userId));
        mvc.perform(get("/api/users/me").header("Authorization", student)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(loginRequest(studentNo))))
                .andExpect(jsonPath("$.code").value(ResultCode.ACCOUNT_DISABLED.getCode()));

        changeStatus(userId, 1, 0);
        String fresh = tokenFor(studentNo);
        assertNotEquals(student, fresh);
        mvc.perform(get("/api/users/me").header("Authorization", student)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").header("Authorization", fresh))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(userId));
    }

    @Test
    void adminCannotDisableSelfOtherAdminOrStudentWithAnActiveBooking() throws Exception {
        Long secondAdmin = addAdmin();
        insertBooking(userId, seatId, start, start.plusHours(1), "PENDING_CHECKIN");
        changeStatus(adminId, 0, ResultCode.FORBIDDEN.getCode());
        changeStatus(secondAdmin, 0, ResultCode.FORBIDDEN.getCode());
        changeStatus(userId, 0, ResultCode.USER_HAS_ACTIVE_BOOKING.getCode());
        changeStatus(userId, 2, ResultCode.PARAM_ERROR.getCode());
        assertEquals(1, userMapper.selectById(adminId).getStatus());
        assertEquals(1, userMapper.selectById(secondAdmin).getStatus());
        assertEquals(1, userMapper.selectById(userId).getStatus());
        mvc.perform(get("/api/users/me").header("Authorization", student)).andExpect(status().isOk());
    }

    @Test
    void userSearchAndCreditViewAreReadOnly() throws Exception {
        jdbc.update("UPDATE user SET credit_score = 50, ban_until = ? WHERE id = ?", LocalDateTime.now().minusDays(1), userId);
        mvc.perform(get("/api/admin/users").param("keyword", studentNo).param("status", "1")
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].role").value("STUDENT"))
                .andExpect(jsonPath("$.data.list[0].creditScore").value(60))
                .andExpect(jsonPath("$.data.list[0].password").doesNotExist());
        mvc.perform(get("/api/admin/users").param("keyword", userMapper.selectById(userId).getNickname())
                        .header("Authorization", admin))
                .andExpect(jsonPath("$.data.list[0].id").value(userId));
        mvc.perform(get("/api/admin/users/{id}/credit", userId).header("Authorization", admin))
                .andExpect(jsonPath("$.data.creditScore").value(60))
                .andExpect(jsonPath("$.data.canBook").value(true));
        assertEquals(50, userMapper.selectById(userId).getCreditScore());
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void seatTypeAndStatusAreValidatedAndSaved() throws Exception {
        mvc.perform(put("/api/admin/seats/{id}", seatId).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(seatChange("POWER", "DISABLED"))))
                .andExpect(jsonPath("$.code").value(0)).andExpect(jsonPath("$.data.seatType").value("POWER"));
        mvc.perform(put("/api/admin/seats/{id}", seatId).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(seatChange("OTHER", "IN_USE"))))
                .andExpect(jsonPath("$.code").value(ResultCode.PARAM_ERROR.getCode()));
        assertEquals("POWER", seatMapper.selectById(seatId).getSeatType());
        assertEquals("DISABLED", seatMapper.selectById(seatId).getStatus());
    }

    @Test
    void bookingSearchCombinesDateStatusStudentAndPage() throws Exception {
        Booking first = insertBooking(userId, seatId, start, start.plusHours(1), "PENDING_CHECKIN");
        insertBooking(userId, seatId, start.plusHours(1), start.plusHours(2), "PENDING_CHECKIN");
        insertBooking(userId, seatId, start.plusHours(2), start.plusHours(3), "CANCELLED");
        insertBooking(userId, seatId, start.plusDays(1), start.plusDays(1).plusHours(1), "PENDING_CHECKIN");
        insertBooking(addStudent(), seatId, start.plusHours(3), start.plusHours(4), "PENDING_CHECKIN");

        mvc.perform(get("/api/admin/bookings").header("Authorization", admin)
                        .param("keyword", studentNo).param("date", start.toLocalDate().toString())
                        .param("status", "PENDING_CHECKIN").param("page", "2").param("size", "1"))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.list.length()").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value(first.getId()))
                .andExpect(jsonPath("$.data.list[0].canCancel").value(true))
                .andExpect(jsonPath("$.data.list[0].checkInCode").doesNotExist());
        mvc.perform(get("/api/admin/bookings").header("Authorization", admin)
                        .param("keyword", userMapper.selectById(userId).getNickname()).param("status", "CANCELLED"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].canCancel").value(false));
    }

    @Test
    void adminCancellationTenMinutesBeforeStartReleasesSeatAndNotifiesWithoutPenalty() throws Exception {
        LocalDateTime soon = LocalDateTime.now().withNano(0).plusMinutes(10);
        Booking booking = insertBooking(userId, seatId, soon, soon.plusHours(1), "PENDING_CHECKIN");
        mvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", admin)
                        .param("reason", "临时检修"))
                .andExpect(jsonPath("$.code").value(0)).andExpect(jsonPath("$.data.penaltyPoints").value(0));

        assertEquals("CANCELLED", bookingMapper.selectById(booking.getId()).getStatus());
        assertEquals(0, bookingMapper.countSeatOverlap(seatId, soon, soon.plusHours(1)));
        assertEquals(100, userMapper.selectById(userId).getCreditScore());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM violation WHERE user_id = ?", Integer.class, userId));
        BookingNotifyMessage message = singleMessage(NotifyEvent.BOOKING_CANCELLED);
        assertEquals(userId, message.getUserId());
        assertTrue(notificationService.handleEvent(message));
        String content = jdbc.queryForObject("SELECT content FROM notification WHERE user_id = ?", String.class, userId);
        assertTrue(content.contains("管理员代取消"));
        assertTrue(content.contains("临时检修"));
        assertTrue(content.contains("未扣除信用分"));
    }

    @Test
    void studentCancellationUsesServerRoleAndChargesAtFifteenMinutes() throws Exception {
        LocalDateTime soon = LocalDateTime.now().withNano(0).plusMinutes(15);
        Booking booking = insertBooking(userId, seatId, soon, soon.plusHours(1), "PENDING_CHECKIN");
        mvc.perform(delete("/api/bookings/{id}", booking.getId()).header("Authorization", student)
                        .param("admin", "true"))
                .andExpect(jsonPath("$.data.penaltyPoints").value(10));
        assertEquals(90, userMapper.selectById(userId).getCreditScore());
        assertEquals(0, bookingMapper.countSeatOverlap(seatId, soon, soon.plusHours(1)));
    }

    @Test
    void startedOrdersAndOtherStudentsOrdersCannotBeCancelled() throws Exception {
        LocalDateTime past = LocalDateTime.now().minusMinutes(1);
        Booking started = insertBooking(userId, seatId, past, past.plusHours(1), "PENDING_CHECKIN");
        Booking other = insertBooking(addStudent(), seatId, start, start.plusHours(1), "PENDING_CHECKIN");

        mvc.perform(delete("/api/bookings/{id}", started.getId()).header("Authorization", admin))
                .andExpect(jsonPath("$.code").value(ResultCode.BOOKING_ALREADY_STARTED.getCode()));
        mvc.perform(delete("/api/bookings/{id}", other.getId()).header("Authorization", student))
                .andExpect(jsonPath("$.code").value(ResultCode.FORBIDDEN.getCode()));
        assertFalse(bookingService.detail(started.getId(), adminId, true).isCanCancel());
        assertEquals(2, bookingMapper.countActiveByRoom(roomId));
        verifyNoInteractions(rabbitTemplate);
    }

    private void assertProtected(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        mvc.perform(request.header("Authorization", student))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(403));
    }

    private void changeStatus(Long id, int status, int code) throws Exception {
        mvc.perform(put("/api/admin/users/{id}/status", id).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":" + status + "}"))
                .andExpect(jsonPath("$.code").value(code));
    }

    private String tokenFor(String number) {
        return "Bearer " + userService.login(loginRequest(number)).getToken();
    }

    private LoginRequest loginRequest(String number) {
        LoginRequest request = new LoginRequest();
        request.setStudentNo(number);
        request.setPassword(password);
        return request;
    }
}
