package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemLinkNotAllowedException extends BusinessException {

    public ItemLinkNotAllowedException() {
        super(ErrorCode.ITEM_LINK_NOT_ALLOWED);
    }
}
