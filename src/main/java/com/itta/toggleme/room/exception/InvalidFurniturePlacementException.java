package com.itta.toggleme.room.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class InvalidFurniturePlacementException extends BusinessException {

    public InvalidFurniturePlacementException() {
        super(ErrorCode.INVALID_FURNITURE_PLACEMENT);
    }
}
