package com.lalo.organizations.internal.membership;

import static org.assertj.core.api.Assertions.*;

import com.lalo.organizations.events.MemberRole;
import com.lalo.shared.UserId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MembershipRulesTests {
    @Test
    void transitions() {
        for (var current : MemberRole.values())
            for (int owners : new int[] {1, 2}) {
                boolean last = current == MemberRole.OWNER && owners == 1;
                if (last)
                    assertThatThrownBy(() -> MembershipRules.requireRemainingOwner(current, owners))
                            .hasMessage("LAST_OWNER");
                else MembershipRules.requireRemainingOwner(current, owners);
                for (var next : MemberRole.values()) {
                    if (last && next != current)
                        assertThatThrownBy(() -> MembershipRules.roleChange(current, next, owners))
                                .hasMessage("LAST_OWNER");
                    else
                        assertThat(MembershipRules.roleChange(current, next, owners))
                                .isEqualTo(current != next);
                }
            }
    }

    @Test
    void removal() {
        var user = new UserId(UUID.randomUUID());
        MembershipRules.rejectSelfRemoval(user, new UserId(UUID.randomUUID()));
        assertThatThrownBy(() -> MembershipRules.rejectSelfRemoval(user, user)).hasMessage("CANNOT_REMOVE_SELF");
    }
}
