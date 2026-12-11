package com.itta.toggleme.report.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ReportSelfException extends BusinessException {

    public ReportSelfException() {
        super(ErrorCode.REPORT_SELF);
    }
}
