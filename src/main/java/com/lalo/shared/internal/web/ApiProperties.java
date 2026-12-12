package com.lalo.shared.internal.web;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("lalo.api")
record ApiProperties(
        URI problemTypeBase, @DefaultValue("64KB") DataSize maxRequestBody) {
    ApiProperties {
        // Unknown-length bodies need one extra byte to detect overflow.
        if (maxRequestBody.toBytes() < 1 || maxRequestBody.toBytes() >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("lalo.api.max-request-body must be between 1 and 2147483646 bytes");
        }
        if (!"https".equalsIgnoreCase(problemTypeBase.getScheme())
                || problemTypeBase.getHost() == null
                || problemTypeBase.getUserInfo() != null
                || problemTypeBase.getQuery() != null
                || problemTypeBase.getFragment() != null
                || !problemTypeBase.getPath().endsWith("/")) {
            throw new IllegalArgumentException("lalo.api.problem-type-base must be an HTTPS URL ending in /");
        }
    }
}
