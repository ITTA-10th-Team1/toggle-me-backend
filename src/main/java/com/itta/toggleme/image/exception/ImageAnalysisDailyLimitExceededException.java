package com.itta.toggleme.image.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ImageAnalysisDailyLimitExceededException extends BusinessException {

    public ImageAnalysisDailyLimitExceededException() {
        super(ErrorCode.IMAGE_ANALYSIS_DAILY_LIMIT_EXCEEDED);
    }
}
