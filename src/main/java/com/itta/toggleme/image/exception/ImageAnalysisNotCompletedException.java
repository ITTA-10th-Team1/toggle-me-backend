package com.itta.toggleme.image.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ImageAnalysisNotCompletedException extends BusinessException {

    public ImageAnalysisNotCompletedException() {
        super(ErrorCode.IMAGE_ANALYSIS_NOT_COMPLETED);
    }
}
