package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class AiConsentRequiredException extends BusinessException {

    public AiConsentRequiredException() {
        super(ErrorCode.AI_CONSENT_REQUIRED);
    }
}
