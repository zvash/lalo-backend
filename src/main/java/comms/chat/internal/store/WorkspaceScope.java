package comms.chat.internal.store;

import comms.shared.WorkspaceId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** TRD 7.4: binds one workspace to the current transaction and sets comms.workspace_id for that transaction. */
@Component
public class WorkspaceScope {
    private static final Object KEY = WorkspaceScope.class;
    private final JdbcClient jdbc;

    WorkspaceScope(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Call first in every chat transaction. The same workspace again does nothing. */
    public void enter(WorkspaceId workspace) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("Chat data needs a transaction");
        var bound = (WorkspaceId) TransactionSynchronizationManager.getResource(KEY);
        if (bound != null) {
            if (!bound.equals(workspace)) throw new IllegalStateException("One workspace per chat transaction");
            return;
        }
        // SET LOCAL cannot take a bind parameter. set_config(…, true) has the same transaction scope.
        jdbc.sql("select set_config('comms.workspace_id', ?, true)")
                .param(workspace.value().toString())
                .query(String.class)
                .single();
        TransactionSynchronizationManager.bindResource(KEY, workspace);
        TransactionSynchronizationManager.registerSynchronization(new Binding(workspace));
    }

    /** Every repository method calls this before SQL, so a missing scope fails loudly instead of reading nothing. */
    void require(WorkspaceId workspace) {
        if (!workspace.equals(TransactionSynchronizationManager.getResource(KEY)))
            throw new IllegalStateException("Enter the workspace scope first");
    }

    private record Binding(WorkspaceId workspace) implements TransactionSynchronization {
        @Override
        public void suspend() {
            TransactionSynchronizationManager.unbindResource(KEY);
        }

        @Override
        public void resume() {
            TransactionSynchronizationManager.bindResource(KEY, workspace);
        }

        @Override
        public void afterCompletion(int status) {
            TransactionSynchronizationManager.unbindResource(KEY);
        }
    }
}
