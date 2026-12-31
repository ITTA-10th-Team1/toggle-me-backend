package com.itta.toggleme.auth.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class LoginTooManyAttemptsException extends BusinessException {

    public LoginTooManyAttemptsException() {
        super(ErrorCode.LOGIN_TOO_MANY_ATTEMPTS);
    }
}
