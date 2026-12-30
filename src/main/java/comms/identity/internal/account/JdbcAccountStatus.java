package comms.identity.internal.account;

import comms.identity.AccountStatus;
import comms.identity.internal.store.IdentityLinkRepository;
import comms.shared.UserId;
import java.util.Collection;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class JdbcAccountStatus implements AccountStatus {
    private final IdentityLinkRepository links;

    JdbcAccountStatus(IdentityLinkRepository links) {
        this.links = links;
    }

    @Override
    public boolean isActive(UserId userId) {
        return active(Set.of(userId)).contains(userId);
    }

    @Override
    public Set<UserId> active(Collection<UserId> userIds) {
        var ids = Set.copyOf(userIds);
        if (ids.size() > MAX_IDS) throw new IllegalArgumentException("Too many users.");
        return ids.isEmpty() ? Set.of() : links.activeUsers(ids);
    }
}
