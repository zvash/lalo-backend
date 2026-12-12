package com.lalo.shared;

/** MVC interceptor order after authentication (TRD §9.1). */
public final class WebOrder {
    public static final int MDC = 50;
    public static final int PERMISSION = 100;
    public static final int IDEMPOTENCY = 200;
    public static final int RATE_LIMIT = 300;

    private WebOrder() {}
}
