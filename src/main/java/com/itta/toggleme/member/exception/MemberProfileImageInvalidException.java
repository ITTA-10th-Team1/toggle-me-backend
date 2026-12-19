package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class MemberProfileImageInvalidException extends BusinessException {

    public MemberProfileImageInvalidException() {
        super(ErrorCode.MEMBER_PROFILE_IMAGE_INVALID);
    }
}
