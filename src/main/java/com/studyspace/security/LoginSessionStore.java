package com.studyspace.security;

import com.studyspace.constants.CommonConstants;
import com.studyspace.entity.User;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/** 白名单用于提前撤销令牌，账号快照用于定位当前会话。 */
@Slf4j
@Component
public class LoginSessionStore {

    private static final String TOKEN_KEY_PREFIX = "login:token:";
    private static final String USER_KEY_PREFIX = "login:user:";
    private static final String FAIL_KEY_PREFIX = "login:fail:";
    private static final String LOCK_KEY_PREFIX = "login:lock:";

    private static final String FIELD_TOKEN = "token";
    private static final String FIELD_STUDENT_NO = "studentNo";
    private static final String FIELD_NICKNAME = "nickname";
    private static final String FIELD_ROLE = "role";
    private static final String FIELD_LOGIN_TIME = "loginTime";

    private final StringRedisTemplate redis;
    /** 是否同一账号只允许一个有效会话（新登录顶掉旧登录） */
    private final boolean singleSession;
    /** 连续失败多少次锁定 */
    @Getter
    private final int maxFailTimes;
    /** 锁定时长（分钟） */
    @Getter
    private final int lockMinutes;
    /** 从首次失败开始计算的计数有效期。 */
    private final int failWindowMinutes;

    public LoginSessionStore(StringRedisTemplate redis,
                             @Value("${login.single-session:true}") boolean singleSession,
                             @Value("${login.max-fail-times:5}") int maxFailTimes,
                             @Value("${login.lock-minutes:15}") int lockMinutes,
                             @Value("${login.fail-window-minutes:15}") int failWindowMinutes) {
        this.redis = redis;
        this.singleSession = singleSession;
        this.maxFailTimes = maxFailTimes;
        this.lockMinutes = lockMinutes;
        this.failWindowMinutes = failWindowMinutes;
    }


    public void save(String token, User user, Duration ttl) {
        String tokenKey = TOKEN_KEY_PREFIX + token;
        String userKey = USER_KEY_PREFIX + user.getId();

        // 单会话模式下先移除旧令牌，避免两个会话同时有效。
        if (singleSession) {
            Object oldToken = redis.opsForHash().get(userKey, FIELD_TOKEN);
            if (oldToken != null && !token.equals(oldToken.toString())) {
                redis.delete(TOKEN_KEY_PREFIX + oldToken);
                log.info("同一账号再次登录，旧会话已被顶下线：userId={}", user.getId());
            }
        }

        redis.opsForValue().set(tokenKey, String.valueOf(user.getId()), ttl);

        Map<String, String> session = new HashMap<>(8);
        session.put(FIELD_TOKEN, token);
        session.put(FIELD_STUDENT_NO, user.getStudentNo());
        session.put(FIELD_NICKNAME, user.getNickname());
        session.put(FIELD_ROLE, user.getRole());
        session.put(FIELD_LOGIN_TIME, CommonConstants.DATE_TIME_FORMATTER.format(LocalDateTime.now()));
        redis.opsForHash().putAll(userKey, session);
        redis.expire(userKey, ttl);
    }

    /** 令牌是否还在白名单里（退出、被顶下线、过期都会返回 false） */
    public boolean isTokenActive(String token) {
        return Boolean.TRUE.equals(redis.hasKey(TOKEN_KEY_PREFIX + token));
    }

    /** 令牌对应的用户 id，令牌不在白名单时为 null */
    public Long userIdOf(String token) {
        String value = redis.opsForValue().get(TOKEN_KEY_PREFIX + token);
        return value == null ? null : Long.valueOf(value);
    }

    /** 用户是否在线（会话快照还在） */
    public boolean isOnline(Long userId) {
        return Boolean.TRUE.equals(redis.hasKey(USER_KEY_PREFIX + userId));
    }

    /** 读取会话快照，没有则返回 null */
    public Map<Object, Object> findSession(Long userId) {
        Map<Object, Object> session = redis.opsForHash().entries(USER_KEY_PREFIX + userId);
        return session.isEmpty() ? null : session;
    }

    /** 旧令牌退出时不能误删用户刚建立的新会话。 */
    public void destroy(String token) {
        Long userId = userIdOf(token);
        redis.delete(TOKEN_KEY_PREFIX + token);
        if (userId == null) {
            return;
        }
        String userKey = USER_KEY_PREFIX + userId;
        Object current = redis.opsForHash().get(userKey, FIELD_TOKEN);
        if (token.equals(current)) {
            redis.delete(userKey);
        }
    }

    /** 单会话模式下，改密或禁用账号需同时清除令牌和会话快照。 */
    public void destroyByUserId(Long userId) {
        String userKey = USER_KEY_PREFIX + userId;
        Object token = redis.opsForHash().get(userKey, FIELD_TOKEN);
        if (token != null) {
            redis.delete(TOKEN_KEY_PREFIX + token);
        }
        redis.delete(userKey);
    }


    /** 失败次数 +1，返回自增后的次数；第一次失败时给计数器设置过期时间 */
    public int increaseFail(String studentNo) {
        String key = FAIL_KEY_PREFIX + studentNo;
        Long times = redis.opsForValue().increment(key);
        if (times != null && times == 1L) {
            redis.expire(key, Duration.ofMinutes(failWindowMinutes));
        }
        return times == null ? 1 : times.intValue();
    }

    /** 登录成功后清零失败计数 */
    public void clearFail(String studentNo) {
        redis.delete(FAIL_KEY_PREFIX + studentNo);
    }

    /** 获取失败次数 */
    public int getFailTimes(String studentNo) {
        String value = redis.opsForValue().get(FAIL_KEY_PREFIX + studentNo);
        return value == null ? 0 : Integer.parseInt(value);
    }

    /** 账号是否处于锁定期 */
    public boolean isLocked(String studentNo) {
        return Boolean.TRUE.equals(redis.hasKey(LOCK_KEY_PREFIX + studentNo));
    }

    /** 锁定账号，并在 key 里记下解锁时间，方便排查 */
    public void lock(String studentNo) {
        Duration ttl = Duration.ofMinutes(lockMinutes);
        redis.opsForValue().set(LOCK_KEY_PREFIX + studentNo,
                CommonConstants.DATE_TIME_FORMATTER.format(LocalDateTime.now().plus(ttl)), ttl);
        log.warn("账号因连续登录失败被锁定：studentNo={}, 锁定时长={}分钟", studentNo, lockMinutes);
    }

    /** 锁定还剩多少秒，没锁返回 0 */
    public long lockRemainSeconds(String studentNo) {
        Long seconds = redis.getExpire(LOCK_KEY_PREFIX + studentNo);
        return seconds == null || seconds < 0 ? 0 : seconds;
    }

}
