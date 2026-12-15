package com.itta.toggleme.auth.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class SocialAccountAlreadyLinkedException extends BusinessException {

    public SocialAccountAlreadyLinkedException() {
        super(ErrorCode.SOCIAL_ACCOUNT_ALREADY_LINKED);
    }
}
