package com.lalo.shared.internal.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;

final class PayloadTooLargeException extends ApiException {
    PayloadTooLargeException() {
        super(CommonErrorCode.PAYLOAD_TOO_LARGE);
    }
}
