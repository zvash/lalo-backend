package com.lalo.shared.internal.web;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("lalo.api")
record ApiProperties(
        URI problemTypeBase, @DefaultValue("64KB") DataSize maxRequestBody) {
    ApiProperties {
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
