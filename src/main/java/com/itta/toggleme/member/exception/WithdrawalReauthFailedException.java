package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class WithdrawalReauthFailedException extends BusinessException {

    public WithdrawalReauthFailedException() {
        super(ErrorCode.WITHDRAWAL_REAUTH_FAILED);
    }
}
