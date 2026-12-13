package fixture.identity;

import com.lalo.shared.ErrorCode;

enum AccessProbeErrorCode implements ErrorCode {
    THING_NOT_FOUND;

    public String code() {
        return name();
    }

    public String title() {
        return "We could not find this thing.";
    }

    public int httpStatus() {
        return 404;
    }
}
