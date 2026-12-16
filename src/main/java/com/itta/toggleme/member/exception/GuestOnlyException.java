package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class GuestOnlyException extends BusinessException {

    public GuestOnlyException() {
        super(ErrorCode.GUEST_ONLY);
    }
}
