package fixture.web;

import com.lalo.identity.internal.IdentityErrorCode;
import com.lalo.shared.ApiException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** In-memory membership and conversation rows for the HTTP visibility tests. */
public final class ProbeConversations {
    public static final UUID ORG = UUID.randomUUID();
    public static final UUID OTHER_ORG = UUID.randomUUID();
    public static final UUID X_CONVERSATION = UUID.randomUUID();
    public static final UUID Y_CONVERSATION = UUID.randomUUID();
    public static final UUID CLOSED_CONVERSATION = UUID.randomUUID();

    private enum Membership {
        ACTIVE,
        LEFT,
        REMOVED
    }

    private static final Map<UUID, Map<String, Membership>> MEMBERSHIPS = Map.of(
            ORG,
                    Map.of(
                            "user", Membership.ACTIVE,
                            "x", Membership.ACTIVE,
                            "y", Membership.ACTIVE,
                            "left-group", Membership.ACTIVE,
                            "removed-group", Membership.ACTIVE,
                            "left-org", Membership.LEFT,
                            "removed-org", Membership.REMOVED),
            OTHER_ORG, Map.of("x", Membership.ACTIVE));

    private record Conversation(UUID orgId, UUID id, boolean open, Map<String, Membership> participants) {}

    private static final List<Conversation> CONVERSATIONS = List.of(
            // Organization access ends before Chat processes the membership change.
            new Conversation(
                    ORG,
                    X_CONVERSATION,
                    true,
                    Map.of("x", Membership.ACTIVE, "left-org", Membership.ACTIVE, "removed-org", Membership.ACTIVE)),
            new Conversation(
                    ORG,
                    Y_CONVERSATION,
                    true,
                    Map.of("y", Membership.ACTIVE, "left-group", Membership.LEFT, "removed-group", Membership.REMOVED)),
            new Conversation(ORG, CLOSED_CONVERSATION, false, Map.of("x", Membership.ACTIVE)));

    private ProbeConversations() {}

    static void requireMembership(UUID orgId, String user) {
        var membership = MEMBERSHIPS.getOrDefault(orgId, Map.of()).get(user);
        if (membership == null) {
            throw new ApiException(IdentityErrorCode.ORGANIZATION_NOT_FOUND);
        }
        if (membership != Membership.ACTIVE) {
            throw new ApiException(IdentityErrorCode.NOT_A_MEMBER);
        }
    }

    static Optional<UUID> findForParticipant(UUID orgId, UUID id, String user) {
        return CONVERSATIONS.stream()
                .filter(row -> row.orgId().equals(orgId)
                        && row.id().equals(id)
                        && row.open()
                        && row.participants().get(user) == Membership.ACTIVE)
                .map(Conversation::id)
                .findFirst();
    }
}
