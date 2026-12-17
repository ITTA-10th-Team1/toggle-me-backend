package com.itta.toggleme.auth.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class LocalAccountRequiredException extends BusinessException {

    public LocalAccountRequiredException() {
        super(ErrorCode.LOCAL_ACCOUNT_REQUIRED);
    }
}
