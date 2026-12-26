package com.studyspace.service;

import com.studyspace.dto.ManualDeductRequest;
import com.studyspace.dto.PageResult;
import com.studyspace.enums.ViolationType;
import com.studyspace.vo.CreditVO;
import com.studyspace.vo.ViolationVO;

public interface ViolationService {

    /** 同一预约只记一次违约，返回本次扣分值。 */
    int recordBookingViolation(Long userId, Long bookingId, ViolationType type);

    CreditVO myCredit(Long userId);

    CreditVO viewCredit(Long userId);

    PageResult<ViolationVO> pageMine(Long userId, int page, int size, String type);

    PageResult<ViolationVO> pageAll(int page, int size, String type, Integer revoked, String keyword);

    /** 已撤销的记录不能再次返分。 */
    ViolationVO revoke(Long violationId, Long operatorId, String reason);

    ViolationVO manualDeduct(Long operatorId, ManualDeductRequest request);
}
