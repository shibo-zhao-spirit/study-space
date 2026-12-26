package com.studyspace.task;

import com.studyspace.service.CheckInService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/** 定期处理超时未签到和到期未签退的预约，避免持续占座。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CheckInScheduledTask {

    private final CheckInService checkInService;

    /** 超时未签到自动判违约，座位立即释放给其他人 */
    @Scheduled(cron = "0 * * * * ?")
    public void releaseTimeoutBookings() {
        List<Long> ids = checkInService.findTimeoutBookingIds();
        if (ids.isEmpty()) {
            return;
        }
        log.info("定时任务：发现 {} 条超时未签到的预约，开始处理", ids.size());
        for (Long id : ids) {
            try {
                checkInService.markNoShow(id);
            } catch (Exception e) {
                log.error("定时任务：处理超时预约 {} 失败", id, e);
            }
        }
    }

    /** 到点自动结束，避免"一直使用中"把座位永久占住 */
    @Scheduled(cron = "0 * * * * ?")
    public void completeFinishedBookings() {
        List<Long> ids = checkInService.findFinishedBookingIds();
        if (ids.isEmpty()) {
            return;
        }
        log.info("定时任务：发现 {} 条已到结束时间的预约，自动完成", ids.size());
        for (Long id : ids) {
            try {
                checkInService.completeExpired(id);
            } catch (Exception e) {
                log.error("定时任务：自动完成预约 {} 失败", id, e);
            }
        }
    }
}
