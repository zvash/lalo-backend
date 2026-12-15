package com.lalo.chat.internal.store;

import com.lalo.shared.OrgId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** TRD 7.4: binds one organization to the current transaction and sets lalo.org_id for that transaction. */
@Component
public class OrgScope {
    private static final Object KEY = OrgScope.class;
    private final JdbcClient jdbc;

    OrgScope(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Call first in every chat transaction. The same organization again does nothing. */
    public void enter(OrgId org) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("Chat data needs a transaction");
        var bound = (OrgId) TransactionSynchronizationManager.getResource(KEY);
        if (bound != null) {
            if (!bound.equals(org)) throw new IllegalStateException("One organization per chat transaction");
            return;
        }
        // SET LOCAL cannot take a bind parameter. set_config(…, true) has the same transaction scope.
        jdbc.sql("select set_config('lalo.org_id', ?, true)")
                .param(org.value().toString())
                .query(String.class)
                .single();
        TransactionSynchronizationManager.bindResource(KEY, org);
        TransactionSynchronizationManager.registerSynchronization(new Binding(org));
    }

    /** Every repository method calls this before SQL, so a missing scope fails loudly instead of reading nothing. */
    void require(OrgId org) {
        if (!org.equals(TransactionSynchronizationManager.getResource(KEY)))
            throw new IllegalStateException("Enter the organization scope first");
    }

    private record Binding(OrgId org) implements TransactionSynchronization {
        @Override
        public void suspend() {
            TransactionSynchronizationManager.unbindResource(KEY);
        }

        @Override
        public void resume() {
            TransactionSynchronizationManager.bindResource(KEY, org);
        }

        @Override
        public void afterCompletion(int status) {
            TransactionSynchronizationManager.unbindResource(KEY);
        }
    }
}
