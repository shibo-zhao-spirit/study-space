package com.studyspace.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** 撤销说明保留在原违约记录中，便于追溯。 */
@Data
public class RevokeViolationRequest {

    /** 撤销说明，可以不填；填了就会追加到违约原因末尾留痕 */
    @Size(max = 100, message = "撤销说明最多 100 个字")
    private String reason;
}
