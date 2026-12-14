package com.lalo.organizations.internal.invitation;

import com.lalo.organizations.internal.store.InvitationRepository;
import com.lalo.shared.*;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

@org.springframework.stereotype.Service
public record InvitationQueries(InvitationRepository invitations, CursorCodec codec) {
    public TokenMatch preview(String token) {
        var match = invitations.findByTokenHash(InvitationRules.hash(token)).orElseThrow(InvitationRules::notFound);
        InvitationRules.requirePending(match);
        return match;
    }

    public <T> CursorPage<T> page(
            OrgId org, @Nullable InvitationStatus status, CursorQuery query, Function<InvitationView, T> mapper) {
        var after = query.cursor() == null ? null : codec.decode(query.cursor(), InvitationPosition.class);
        if (after != null && !after.orgId().equals(org.value()))
            throw ApiException.validation(
                    List.of(new FieldViolation("cursor", "INVALID_FORMAT", "Use a cursor for this organization.")));
        int limit = query.limitOrDefault();
        return CursorPage.fromLookahead(
                invitations.page(org, status, after, limit + 1),
                limit,
                row -> new InvitationPosition(1, "createdAtDesc", org.value(), row.createdAt(), row.id()),
                mapper,
                codec);
    }

    public InvitationRole offeredRole(OrgId org, java.util.UUID id) {
        return invitations
                .stored(org, id)
                .orElseThrow(InvitationRules::notFound)
                .role();
    }
}
