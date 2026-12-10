package com.lalo;

/** Keep in sync with compose.yaml. Renovate updates both in one pull request (TRD 14.5). */
public final class TestImages {

    public static final String POSTGRES = "postgres:18";
    public static final String VALKEY = "valkey/valkey:9";
    public static final String KEYCLOAK = "quay.io/keycloak/keycloak:26.8";

    private TestImages() {
    }
}