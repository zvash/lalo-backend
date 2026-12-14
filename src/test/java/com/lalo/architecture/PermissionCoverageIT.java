package com.lalo.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.identity.RequiresPermission;
import com.lalo.identity.internal.access.OrganizationRoute;
import fixture.identity.AccessWebTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@AccessWebTest
class PermissionCoverageIT {
    @Test
    void coversLiveMappings(
            @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings) {
        var handlers = mappings.getHandlerMethods();
        assertThat(handlers).isNotEmpty();
        handlers.forEach((info, handler) -> {
            for (var path : info.getPatternValues())
                assertThat(OrganizationRoute.violation(path, handler.hasMethodAnnotation(RequiresPermission.class)))
                        .as("%s %s", handler, path)
                        .isEmpty();
        });
    }
}
