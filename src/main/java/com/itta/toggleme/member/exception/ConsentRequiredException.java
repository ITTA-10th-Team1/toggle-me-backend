package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ConsentRequiredException extends BusinessException {

    public ConsentRequiredException() {
        super(ErrorCode.CONSENT_REQUIRED);
    }
}
