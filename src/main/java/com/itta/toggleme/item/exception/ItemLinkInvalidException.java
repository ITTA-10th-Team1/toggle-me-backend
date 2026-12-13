package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemLinkInvalidException extends BusinessException {

    public ItemLinkInvalidException() {
        super(ErrorCode.ITEM_LINK_INVALID);
    }
}
