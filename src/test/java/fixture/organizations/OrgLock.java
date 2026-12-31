package fixture.organizations;

import comms.shared.OrgId;
import java.sql.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class OrgLock implements AutoCloseable {
    private final Connection connection;

    public OrgLock(PostgreSQLContainer db, OrgId org) throws SQLException {
        this(db, "organization", org.value());
    }

    public OrgLock(PostgreSQLContainer db, comms.shared.WorkspaceId ws) throws SQLException {
        this(db, "workspace", ws.value());
    }

    private OrgLock(PostgreSQLContainer db, String table, java.util.UUID id) throws SQLException {
        connection = DriverManager.getConnection(db.getJdbcUrl(), "comms_owner", "local-owner");
        try {
            connection.setAutoCommit(false);
            try (var stmt =
                    connection.prepareStatement("select id from org." + table + " where id=? for no key update")) {
                stmt.setObject(1, id);
                try (var rs = stmt.executeQuery()) {
                    if (!rs.next()) throw new SQLException("Missing organization");
                }
            }
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
    }

    public void demote(OrgId org, comms.shared.UserId user) throws SQLException {
        try (var stmt = connection.prepareStatement(
                "update org.organization_member set role='MEMBER' where org_id=? and user_id=?")) {
            stmt.setObject(1, org.value());
            stmt.setObject(2, user.value());
            stmt.executeUpdate();
        }
    }

    public void close() throws SQLException {
        try {
            connection.commit();
        } finally {
            connection.close();
        }
    }
}
