package com.itta.toggleme.weather.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class WeatherCoordinatesOutOfRangeException extends BusinessException {

    public WeatherCoordinatesOutOfRangeException() {
        super(ErrorCode.INVALID_INPUT_VALUE);
    }
}
