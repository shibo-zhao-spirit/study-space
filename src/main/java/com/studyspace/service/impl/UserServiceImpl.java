package com.studyspace.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.constants.UserConstants;
import com.studyspace.constants.CommonConstants;
import com.studyspace.dto.PageResult;
import com.studyspace.mapper.BookingMapper;
import com.studyspace.dto.ChangePasswordRequest;
import com.studyspace.dto.LoginRequest;
import com.studyspace.dto.RegisterRequest;
import com.studyspace.dto.UpdateProfileRequest;
import com.studyspace.entity.User;
import com.studyspace.mapper.UserMapper;
import com.studyspace.security.JwtUtil;
import com.studyspace.security.LoginSessionStore;
import com.studyspace.service.CreditService;
import com.studyspace.service.UserService;
import com.studyspace.vo.LoginVO;
import com.studyspace.vo.UserVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final LoginSessionStore loginSessionStore;
    private final CreditService creditService;
    private final BookingMapper bookingMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO register(RegisterRequest request) {
        Long sameNo = userMapper.selectCount(new LambdaQueryWrapper<User>()
                .eq(User::getStudentNo, request.getStudentNo()));
        if (sameNo != null && sameNo > 0) {
            throw new BusinessException(ResultCode.STUDENT_NO_EXISTS);
        }

        if (StringUtils.hasText(request.getEmail())) {
            Long sameEmail = userMapper.selectCount(new LambdaQueryWrapper<User>()
                    .eq(User::getEmail, request.getEmail()));
            if (sameEmail != null && sameEmail > 0) {
                throw new BusinessException(ResultCode.EMAIL_EXISTS);
            }
        }

        User user = new User();
        user.setStudentNo(request.getStudentNo().trim());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getNickname().trim());
        user.setEmail(StringUtils.hasText(request.getEmail()) ? request.getEmail().trim() : null);
        user.setPhone(StringUtils.hasText(request.getPhone()) ? request.getPhone().trim() : null);
        user.setRole(UserConstants.ROLE_STUDENT);
        user.setCreditScore(UserConstants.DEFAULT_CREDIT_SCORE);
        user.setStatus(UserConstants.STATUS_NORMAL);
        userMapper.insert(user);

        log.info("学生注册成功：studentNo={}, id={}", user.getStudentNo(), user.getId());
        return UserVO.from(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO login(LoginRequest request) {
        String studentNo = request.getStudentNo().trim();

        // 锁定期间跳过验密，阻止继续尝试。
        if (loginSessionStore.isLocked(studentNo)) {
            long remainMinutes = Math.max(1, loginSessionStore.lockRemainSeconds(studentNo) / 60);
            throw new BusinessException(ResultCode.LOGIN_LOCKED,
                    "密码错误次数过多，账号已锁定，请 " + remainMinutes + " 分钟后再试");
        }

        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getStudentNo, studentNo));

        // 统一登录失败提示，避免暴露学号是否已注册。
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            int failTimes = loginSessionStore.increaseFail(studentNo);
            int maxTimes = loginSessionStore.getMaxFailTimes();
            if (failTimes >= maxTimes) {
                // 锁定后清零，避免解锁后因旧计数再次锁定。
                loginSessionStore.lock(studentNo);
                loginSessionStore.clearFail(studentNo);
                throw new BusinessException(ResultCode.LOGIN_LOCKED,
                        "密码错误 " + failTimes + " 次，账号已锁定 " + loginSessionStore.getLockMinutes() + " 分钟");
            }
            throw new BusinessException(ResultCode.ACCOUNT_NOT_FOUND,
                    "学号或密码错误，还可尝试 " + (maxTimes - failTimes) + " 次");
        }
        // 验密期间管理员可能刚禁用账号。锁后再确认，并在释放用户锁前写好会话。
        User current = userMapper.selectByIdForUpdate(user.getId());
        if (current == null || !current.getPassword().equals(user.getPassword())) {
            throw new BusinessException(ResultCode.ACCOUNT_NOT_FOUND);
        }
        if (current.getStatus() != UserConstants.STATUS_NORMAL) {
            throw new BusinessException(ResultCode.ACCOUNT_DISABLED);
        }

        loginSessionStore.clearFail(studentNo);
        String token = jwtUtil.generateToken(current.getId(), current.getStudentNo(), current.getRole());
        loginSessionStore.save(token, current, Duration.ofSeconds(jwtUtil.getExpiresInSeconds()));
        log.info("登录成功：studentNo={}, userId={}", current.getStudentNo(), current.getId());
        return new LoginVO(token, "Bearer", jwtUtil.getExpiresInSeconds(), creditService.userView(current, LocalDateTime.now()));
    }

    @Override
    public void logout(String token) {
        Long userId = loginSessionStore.userIdOf(token);
        loginSessionStore.destroy(token);
        log.info("退出登录，令牌已失效：userId={}", userId);
    }

    @Override
    public UserVO getProfile(Long userId) {
        return creditService.userView(requireUser(userId), LocalDateTime.now());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO updateProfile(Long userId, UpdateProfileRequest request) {
        User user = requireUser(userId);
        if (request.getNickname() == null && request.getEmail() == null && request.getPhone() == null) {
            return creditService.userView(user, LocalDateTime.now());
        }
        // 只写本次修改的字段，不能用读到的旧分数覆盖并发发生的扣分或恢复。
        LambdaUpdateWrapper<User> update = new LambdaUpdateWrapper<User>().eq(User::getId, userId);
        if (request.getNickname() != null) {
            update.set(User::getNickname, request.getNickname().trim());
        }
        if (request.getEmail() != null) {
            String email = request.getEmail().trim();
            if (StringUtils.hasText(email)) {
                Long sameEmail = userMapper.selectCount(new LambdaQueryWrapper<User>()
                        .eq(User::getEmail, email)
                        .ne(User::getId, userId));
                if (sameEmail != null && sameEmail > 0) {
                    throw new BusinessException(ResultCode.EMAIL_EXISTS);
                }
            }
            update.set(User::getEmail, StringUtils.hasText(email) ? email : null);
        }
        if (request.getPhone() != null) {
            String phone = request.getPhone().trim();
            update.set(User::getPhone, StringUtils.hasText(phone) ? phone : null);
        }

        userMapper.update(update);
        return getProfile(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = requireUser(userId);

        // 先校验原密码，避免仅凭令牌就能改密。
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new BusinessException(ResultCode.ACCOUNT_NOT_FOUND, "原密码不正确");
        }
        if (request.getOldPassword().equals(request.getNewPassword())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "新密码不能与原密码相同");
        }

        userMapper.update(new LambdaUpdateWrapper<User>()
                .eq(User::getId, userId)
                .set(User::getPassword, passwordEncoder.encode(request.getNewPassword())));

        // 改密后移除会话，旧令牌立即失效。
        loginSessionStore.destroyByUserId(userId);
        log.info("用户修改密码成功，旧会话已销毁：userId={}", userId);
    }

    @Override
    public PageResult<UserVO> pageUsers(int page, int size, String keyword, Integer status) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(1, size), CommonConstants.MAX_PAGE_SIZE);
        LambdaQueryWrapper<User> query = new LambdaQueryWrapper<User>().eq(status != null, User::getStatus, status);
        if (StringUtils.hasText(keyword)) {
            String key = keyword.trim();
            query.and(w -> w.like(User::getStudentNo, key).or().like(User::getNickname, key));
        }
        long total = userMapper.selectCount(query);
        if (total == 0) {
            return PageResult.empty(safePage, safeSize);
        }
        query.select(User::getId, User::getStudentNo, User::getNickname, User::getRole, User::getCreditScore,
                        User::getBanUntil, User::getStatus)
                .orderByAsc(User::getId)
                .last("LIMIT " + (long) (safePage - 1) * safeSize + ", " + safeSize);
        LocalDateTime now = LocalDateTime.now();
        List<UserVO> list = new ArrayList<>();
        for (User user : userMapper.selectList(query)) {
            list.add(creditService.userView(user, now));
        }
        return new PageResult<>(total, safePage, safeSize, list);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long userId, Long operatorId, int status) {
        if (status != 0 && status != UserConstants.STATUS_NORMAL) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "账号状态只能为 0 或 1");
        }
        User user = userMapper.selectByIdForUpdate(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "账号不存在");
        }
        if (userId.equals(operatorId) || !UserConstants.ROLE_STUDENT.equals(user.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能启停其他学生的账号");
        }
        if (status == 0 && bookingMapper.countActiveByUser(userId) > 0) {
            throw new BusinessException(ResultCode.USER_HAS_ACTIVE_BOOKING);
        }
        userMapper.update(new LambdaUpdateWrapper<User>().eq(User::getId, userId).set(User::getStatus, status));
        if (status == 0) {
            // 数据库回滚时保留原会话，避免禁用失败却让学生掉线。
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    loginSessionStore.destroyByUserId(userId);
                }
            });
        }
        log.info("修改学生状态：userId={}, status={}, operatorId={}", userId, status, operatorId);
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }
}
