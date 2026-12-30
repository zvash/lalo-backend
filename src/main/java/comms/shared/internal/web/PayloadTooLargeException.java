package comms.shared.internal.web;

import comms.shared.ApiException;
import comms.shared.CommonErrorCode;

final class PayloadTooLargeException extends ApiException {
    PayloadTooLargeException() {
        super(CommonErrorCode.PAYLOAD_TOO_LARGE);
    }
}
