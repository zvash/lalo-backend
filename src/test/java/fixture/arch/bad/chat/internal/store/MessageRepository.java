package fixture.arch.bad.chat.internal.store;

import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.OrgId;
import java.util.UUID;

interface MessageRepository {
    void findAll(UUID id);

    @NotTenantScoped(reason = "Read all messages.")
    void readAll();

    void insert(Envelope row);

    record ScopedRow(OrgId orgId) {}

    record Envelope(ScopedRow row) {
        OrgId orgId() {
            return row.orgId();
        }
    }
}
