package comms.chat;

import static org.assertj.core.api.Assertions.*;

import comms.chat.internal.store.*;
import comms.identity.spi.MembershipStatus;
import comms.identity.spi.OrganizationRole;
import comms.shared.*;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@AccessWebTest
class WorkspaceScopeIT {
    @Autowired
    WorkspaceScope scope;

    @Autowired
    ConversationMemberRepository members;

    @Autowired
    ChatWriteAccess writes;

    @Autowired
    MembershipRows rows;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    private final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    private final WorkspaceId other = new WorkspaceId(UUID.randomUUID());
    private final UserId user = new UserId(UUID.randomUUID());

    private String setting() {
        return jdbc.sql("select coalesce(current_setting('comms.workspace_id',true),'')")
                .query(String.class)
                .single();
    }

    private int pid() {
        return jdbc.sql("select pg_backend_pid()").query(Integer.class).single();
    }

    private void assertUnscoped() {
        assertThat(setting()).isEmpty();
        assertThatIllegalStateException()
                .isThrownBy(() -> members.activeConversationIds(org, user))
                .withMessage("Enter the organization scope first");
    }

    @Test
    void requiresTransactionAndMatchingScope() {
        assertThatIllegalStateException().isThrownBy(() -> scope.enter(org));
        tx.executeWithoutResult(t -> {
            assertUnscoped();
            scope.enter(org);
            scope.enter(org);
            assertThatIllegalStateException().isThrownBy(() -> scope.enter(other));
            assertThatIllegalStateException().isThrownBy(() -> members.activeConversationIds(other, user));
            assertThat(setting()).isEqualTo(org.value().toString());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reusedConnectionIsUnscopedAfterCompletion(boolean rollback) {
        int original = tx.execute(t -> {
            scope.enter(org);
            if (rollback) t.setRollbackOnly();
            return pid();
        });
        // The pool can hand out another session first. Check each, including the original.
        for (int i = 0; i < 20; i++) {
            int next = tx.execute(t -> {
                assertUnscoped();
                return pid();
            });
            if (next == original) return;
        }
        fail("Did not reuse the original PostgreSQL connection");
    }

    @Test
    void independentTransactionSuspendsAndRestoresScope() {
        var nested = new TransactionTemplate(tx.getTransactionManager());
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(t -> {
            scope.enter(org);
            nested.executeWithoutResult(inner -> {
                assertUnscoped();
                scope.enter(other);
                assertThat(setting()).isEqualTo(other.value().toString());
            });
            assertThat(setting()).isEqualTo(org.value().toString());
            assertThat(members.activeConversationIds(org, user)).isEmpty();
        });
    }

    @Test
    void writeCheckRequiresScopeAndCurrentMembership() {
        rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        tx.executeWithoutResult(t -> {
            assertThatIllegalStateException().isThrownBy(() -> writes.lockAndCheck(org, user));
            scope.enter(org);
            writes.lockAndCheck(org, user);
        });
        rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.LEFT);
        assertThatThrownBy(() -> tx.executeWithoutResult(t -> {
                    scope.enter(org);
                    writes.lockAndCheck(org, user);
                }))
                .isInstanceOf(ApiException.class)
                .hasMessage("NOT_A_MEMBER");
    }
}
