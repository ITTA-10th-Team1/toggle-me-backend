package com.itta.toggleme.item.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ItemPhotoNotAllowedException extends BusinessException {

    public ItemPhotoNotAllowedException() {
        super(ErrorCode.ITEM_PHOTO_NOT_ALLOWED);
    }
}
