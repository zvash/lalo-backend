package fixture.db;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class LockWaits {
    private LockWaits() {}

    public static int count(PostgreSQLContainer postgres) throws SQLException {
        try (var connection = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var statement = connection.createStatement();
                var rows = statement.executeQuery(
                        "select count(*) from pg_stat_activity where usename='comms_app' and wait_event_type='Lock'")) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
