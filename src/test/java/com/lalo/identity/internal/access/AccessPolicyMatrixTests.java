package com.lalo.identity.internal.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lalo.identity.Permission;
import com.lalo.identity.spi.*;
import com.lalo.identity.spi.MembershipProvider;
import com.lalo.shared.ApiException;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import fixture.identity.PermissionMatrix.Caller;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

class AccessPolicyMatrixTests {
    private final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
    private final OrgId org = new OrgId(UUID.randomUUID());
    private final UserId user = new UserId(UUID.randomUUID());

    private MembershipAccessPolicy policy() {
        return new MembershipAccessPolicy(beans.getBeanProvider(MembershipProvider.class));
    }

    @ParameterizedTest(name = "ID-10: {0} asks for {1}")
    @MethodSource("fixture.identity.PermissionMatrix#cases")
    void check(Caller caller, Permission p) {
        var memberships = new CountingProvider();
        beans.registerSingleton("memberships", memberships);
        memberships.caller = caller;
        var policy = policy();
        for (int i = 0; i < 2; i++) {
            if (caller.expected(p).equals("OK")) policy.check(user, org, p);
            else
                assertThatThrownBy(() -> policy.check(user, org, p)).isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.errorCode().code()).isEqualTo(caller.expected(p));
                    assertThat(e.detail()).isNull();
                    assertThat(e.properties()).isEmpty();
                });
        }
        if (Set.of("OK", "FORBIDDEN").contains(caller.expected(p)))
            assertThat(policy.allows(user, org, p)).isEqualTo(caller.expected(p).equals("OK"));
        else assertThatThrownBy(() -> policy.allows(user, org, p)).hasMessage(caller.expected(p));
        assertThat(memberships.calls).isEqualTo(3);
    }

    private static class CountingProvider implements MembershipProvider {
        Caller caller;
        int calls;

        public Optional<Membership> find(OrgId o, UserId u) {
            calls++;
            return switch (caller) {
                case UNKNOWN, NEVER_JOINED -> Optional.empty();
                case LEFT, REMOVED ->
                    Optional.of(new Membership(OrganizationRole.MEMBER, MembershipStatus.valueOf(caller.name())));
                default ->
                    Optional.of(new Membership(OrganizationRole.valueOf(caller.name()), MembershipStatus.ACTIVE));
            };
        }
    }

    @Test
    void noProvider() {
        var policy = policy();
        for (var p : Permission.values())
            assertThatThrownBy(() -> policy.check(user, org, p))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("ORGANIZATION_NOT_FOUND");
    }

    @Test
    void ambiguous() {
        beans.registerSingleton("one", new CountingProvider());
        beans.registerSingleton("two", new CountingProvider());
        assertThatThrownBy(this::policy).isInstanceOf(IllegalStateException.class);
    }
}
