package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemLinkPreviewLimitExceededException extends BusinessException {

    public ItemLinkPreviewLimitExceededException() {
        super(ErrorCode.ITEM_LINK_PREVIEW_LIMIT_EXCEEDED);
    }
}
