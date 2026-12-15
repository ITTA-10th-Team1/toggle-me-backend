package com.itta.toggleme.global.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ContentNotAllowedException extends BusinessException {

    public ContentNotAllowedException() {
        super(ErrorCode.CONTENT_NOT_ALLOWED);
    }
}
