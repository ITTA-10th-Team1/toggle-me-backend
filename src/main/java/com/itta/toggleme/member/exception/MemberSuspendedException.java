package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class MemberSuspendedException extends BusinessException {

    public MemberSuspendedException() {
        super(ErrorCode.MEMBER_SUSPENDED);
    }
}
