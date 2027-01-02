package com.itta.toggleme.report.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class PendingReportExistsException extends BusinessException {

    public PendingReportExistsException() {
        super(ErrorCode.REPORT_PENDING_EXISTS);
    }
}
