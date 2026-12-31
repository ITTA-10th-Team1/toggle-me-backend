package com.itta.toggleme.room.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class FurnitureDesignAlreadyPlacedException extends BusinessException {

    public FurnitureDesignAlreadyPlacedException() {
        super(ErrorCode.FURNITURE_DESIGN_ALREADY_PLACED);
    }
}
