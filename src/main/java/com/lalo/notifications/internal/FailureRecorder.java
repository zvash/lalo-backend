package com.lalo.notifications.internal;

import com.lalo.notifications.internal.store.EmailLogRepository;
import com.lalo.shared.OrgId;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.support.*;

final class FailureRecorder implements TransactionSynchronization {
    private final OrgId org;
    private final String key;
    private final EmailLogRepository log;
    private final EmailMetrics metrics;
    private @Nullable String error;

    FailureRecorder(OrgId org, String key, EmailLogRepository log, EmailMetrics metrics) {
        this.org = org;
        this.key = key;
        this.log = log;
        this.metrics = metrics;
        TransactionSynchronizationManager.registerSynchronization(this);
    }

    void type(String name) {
        if (name.matches("[A-Za-z][A-Za-z0-9_.$]{0,199}")) error = name;
    }

    @Override
    public void afterCompletion(int status) {
        if (status != STATUS_ROLLED_BACK) return;
        metrics.failed();
        try {
            log.recordFailure(org, key, "INVITATION", error);
        } catch (RuntimeException ignored) {
            // Best effort only. The publication registry owns retries and the async handler logs the failure.
        }
    }
}
