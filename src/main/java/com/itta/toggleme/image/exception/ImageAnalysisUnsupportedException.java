package com.itta.toggleme.image.exception;

import com.itta.toggleme.global.exception.BusinessException;
import com.itta.toggleme.global.exception.ErrorCode;

public class ImageAnalysisUnsupportedException extends BusinessException {

    public ImageAnalysisUnsupportedException() {
        super(ErrorCode.IMAGE_ANALYSIS_UNSUPPORTED);
    }
}
