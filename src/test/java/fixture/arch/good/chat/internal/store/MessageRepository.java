package fixture.arch.good.chat.internal.store;

import comms.shared.WorkspaceId;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

abstract class MessageRepository {
    private JdbcClient jdbc;

    abstract MessageRow find(WorkspaceId workspaceId, UUID id);

    abstract void insert(MessageRow row);

    private void privateHelper() {}

    static void staticHelper() {}

    record MessageRow(UUID id, WorkspaceId workspaceId) {}
}
