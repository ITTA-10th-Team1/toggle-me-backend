package com.itta.toggleme.dashboard.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class AdminNoticeNotFoundException extends BusinessException {

    public AdminNoticeNotFoundException() {
        super(ErrorCode.ADMIN_NOTICE_NOT_FOUND);
    }
}
