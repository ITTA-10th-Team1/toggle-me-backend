package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ConsentRequiredTypeException extends BusinessException {

    public ConsentRequiredTypeException() {
        super(ErrorCode.CONSENT_REQUIRED_TYPE);
    }
}
