package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemLinkAgeRestrictedException extends BusinessException {

    public ItemLinkAgeRestrictedException() {
        super(ErrorCode.ITEM_LINK_AGE_RESTRICTED);
    }
}
