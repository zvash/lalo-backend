package com.lalo;

/** Keep service images in sync with compose.yaml. Pin test-only tools here (TRD 14.11). */
public final class TestImages {

    public static final String MAILPIT = "axllent/mailpit:v1.35.1";
    public static final String POSTGRES = "postgres:18";
    public static final String VALKEY = "valkey/valkey:9";
    public static final String KEYCLOAK = "quay.io/keycloak/keycloak:26.8";
    public static final String OASDIFF = "tufin/oasdiff:v1.43.0";

    /** Built from dev/opensearch/Dockerfile, which pins the version and adds analysis-icu. */
    public static final String OPENSEARCH = "lalo-opensearch-test";

    public static final String OPENSEARCH_CONTEXT = "dev/opensearch";

    private TestImages() {}
}
