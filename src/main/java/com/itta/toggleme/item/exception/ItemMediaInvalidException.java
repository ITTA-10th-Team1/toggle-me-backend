package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemMediaInvalidException extends BusinessException {

    public ItemMediaInvalidException() {
        super(ErrorCode.ITEM_MEDIA_INVALID);
    }
}
