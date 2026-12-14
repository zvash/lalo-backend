package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@AccessWebTest
class MembershipProviderWiringIT {
    @Autowired
    List<MembershipProvider> providers;

    @Test
    void exactlyOne() {
        assertThat(providers).singleElement().satisfies(p -> assertThat(
                        org.springframework.aop.support.AopUtils.getTargetClass(p)
                                .getPackageName())
                .isEqualTo("com.lalo.organizations.internal.membership"));
    }
}
