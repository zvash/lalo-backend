package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.spi.*;
import comms.shared.*;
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
                .isEqualTo("comms.organizations.internal.membership"));
    }
}
