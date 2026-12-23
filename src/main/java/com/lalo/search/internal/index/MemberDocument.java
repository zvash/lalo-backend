package com.lalo.search.internal.index;

import com.lalo.organizations.DirectoryMember;
import com.lalo.shared.OrgId;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** TRD 11.1. Membership names and email only. Never add profile names (ORG-19). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MemberDocument(
        UUID orgId,
        UUID userId,
        String role,
        String username,
        @Nullable String nickname,
        String email,
        Instant joinedAt)
        implements IndexDocument {
    public static MemberDocument of(OrgId org, DirectoryMember member) {
        return new MemberDocument(
                org.value(),
                member.userId().value(),
                member.role().name(),
                member.username(),
                member.nickname(),
                member.email(),
                member.joinedAt());
    }

    @Override
    public String toString() {
        return "MemberDocument[orgId=" + orgId + ", userId=" + userId + "]";
    }
}
