package fixture.identity;

import com.lalo.identity.spi.MembershipProvider;
import com.lalo.identity.spi.MembershipStatus;
import com.lalo.identity.spi.OrganizationRole;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class TestMemberships implements MembershipProvider {
    private record Key(OrgId org, UserId user) {}

    private final ConcurrentHashMap<Key, Membership> entries = new ConcurrentHashMap<>();
    private final AtomicInteger calls = new AtomicInteger();

    public void put(OrgId org, UserId user, OrganizationRole role, MembershipStatus status) {
        entries.put(new Key(org, user), new Membership(role, status));
    }

    public void remove(OrgId org, UserId user) {
        entries.remove(new Key(org, user));
    }

    public int calls() {
        return calls.get();
    }

    @Override
    public Optional<Membership> find(OrgId org, UserId user) {
        calls.incrementAndGet();
        return Optional.ofNullable(entries.get(new Key(org, user)));
    }
}
