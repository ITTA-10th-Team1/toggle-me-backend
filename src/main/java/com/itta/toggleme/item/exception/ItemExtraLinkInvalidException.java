package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemExtraLinkInvalidException extends BusinessException {

    public ItemExtraLinkInvalidException() {
        super(ErrorCode.ITEM_EXTRA_LINK_INVALID);
    }
}
