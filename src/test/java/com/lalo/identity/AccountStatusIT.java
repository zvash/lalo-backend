package com.lalo.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.lalo.shared.UserId;
import fixture.db.OwnerJdbc;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.postgresql.PostgreSQLContainer;

class AccountStatusIT extends AccountHttpTestSupport {
    @Autowired
    AccountStatus accounts;

    @Autowired
    PostgreSQLContainer db;

    @Test
    void readsCurrentStatusAndExcludesUnknownAndDisabledUsers() {
        var user = new UserId(success(get(token())));
        var unknown = new UserId(UUID.randomUUID());
        var users = List.of(user, unknown, user);
        assertThat(accounts.isActive(user)).isTrue();
        assertThat(accounts.isActive(unknown)).isFalse();
        assertThat(accounts.active(users)).containsExactly(user);

        new OwnerJdbc(db)
                .client()
                .sql("update iam.identity_link set status='DISABLED' where user_id=?")
                .param(user.value())
                .update();
        assertThat(accounts.isActive(user)).isFalse();
        assertThat(accounts.active(users)).isEmpty();
    }

    @Test
    void limitsDistinctUsersOnly() {
        assertThat(accounts.active(List.of())).isEmpty();
        var ids = new ArrayList<UserId>();
        for (int i = 0; i < 1000; i++) ids.add(new UserId(UUID.randomUUID()));
        ids.add(ids.getFirst());
        assertThat(accounts.active(ids)).isEmpty();
        ids.add(new UserId(UUID.randomUUID()));
        assertThatIllegalArgumentException().isThrownBy(() -> accounts.active(ids));
    }
}
