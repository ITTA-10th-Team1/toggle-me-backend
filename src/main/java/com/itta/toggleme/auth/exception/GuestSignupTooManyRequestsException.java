package com.itta.toggleme.auth.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class GuestSignupTooManyRequestsException extends BusinessException {

    public GuestSignupTooManyRequestsException() {
        super(ErrorCode.GUEST_SIGNUP_TOO_MANY_REQUESTS);
    }
}
