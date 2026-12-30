package fixture.db;

import java.util.function.Consumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class OwnerJdbc {
    private final DriverManagerDataSource source;

    public OwnerJdbc(PostgreSQLContainer db) {
        source = new DriverManagerDataSource(db.getJdbcUrl(), "comms_owner", "local-owner");
    }

    public JdbcClient client() {
        return JdbcClient.create(source);
    }

    public void rollback(Consumer<JdbcClient> test) {
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            test.accept(client());
        });
    }

    public static String month(JdbcClient jdbc, int offset) {
        return jdbc.sql("""
select to_char(date_trunc('month',now() at time zone 'UTC') + make_interval(months => ?), '"iam.security_audit_log_y"YYYY"m"MM')
""").param(offset).query(String.class).single();
    }
}
