package com.itta.toggleme.auth.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class InvalidGoogleTokenException extends BusinessException {

    public InvalidGoogleTokenException() {
        super(ErrorCode.INVALID_GOOGLE_TOKEN);
    }
}
