package com.itta.toggleme.auth.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class GoogleApiException extends BusinessException {

    public GoogleApiException() {
        super(ErrorCode.GOOGLE_API_ERROR);
    }
}
