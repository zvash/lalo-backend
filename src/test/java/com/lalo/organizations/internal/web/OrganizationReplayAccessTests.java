package com.lalo.organizations.internal.web;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class OrganizationReplayAccessTests {
    @Test
    void rejectsInvalidLocations() {
        var guard = new OrganizationReplayAccess(org.mockito.Mockito.mock(com.lalo.identity.AccessPolicy.class));
        for (String location : new String[] {
            null, "", "/v1/orgs/1-2-3-4-5", "https://example.test/v1/orgs/" + java.util.UUID.randomUUID()
        }) assertThatIllegalStateException().isThrownBy(() -> guard.check(null, 201, location, new byte[0]));
    }
}
