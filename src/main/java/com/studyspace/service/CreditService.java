package com.studyspace.service;

import com.studyspace.entity.User;
import com.studyspace.mapper.UserMapper;
import com.studyspace.mq.NotifyMessages;
import com.studyspace.mq.NotifyProducer;
import com.studyspace.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class CreditService {
    private final UserMapper userMapper;
    private final NotifyProducer notifyProducer;

    @Value("${booking.credit-limit}")
    private int creditLimit;

    @Transactional(rollbackFor = Exception.class)
    public void recoverIfExpired(Long userId, LocalDateTime now) {
        // 第一次更新会清空截止时间，并发或重复请求就无法再次更新并发送通知。
        if (userMapper.recoverExpiredCredit(userId, creditLimit, now) == 1) {
            notifyProducer.publishAfterCommit(NotifyMessages.creditRestored(userId, creditLimit, now));
        }
    }

    public boolean isRecoveryDue(User user, LocalDateTime now) {
        return user.getCreditScore() != null && user.getCreditScore() < creditLimit
                && user.getBanUntil() != null && !user.getBanUntil().isAfter(now);
    }

    public UserVO userView(User user, LocalDateTime now) {
        UserVO view = UserVO.from(user);
        // 浏览资料或用户列表时只显示到期后的分数，避免逐人写库和发通知。
        if (isRecoveryDue(user, now)) {
            view.setCreditScore(creditLimit);
            view.setBanUntil(null);
        }
        return view;
    }
}
