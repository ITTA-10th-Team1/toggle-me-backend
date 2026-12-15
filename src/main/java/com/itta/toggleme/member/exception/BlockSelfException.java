package com.itta.toggleme.member.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class BlockSelfException extends BusinessException {

    public BlockSelfException() {
        super(ErrorCode.BLOCK_SELF);
    }
}
