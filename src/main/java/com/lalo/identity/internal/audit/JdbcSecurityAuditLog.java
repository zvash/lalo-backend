package com.lalo.identity.internal.audit;

import com.lalo.identity.*;
import com.lalo.identity.internal.store.SecurityAuditLogRepository;
import com.lalo.shared.UuidV7;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
class JdbcSecurityAuditLog implements SecurityAuditLog {
    private final UuidV7 ids;
    private final SecurityAuditLogRepository repository;

    JdbcSecurityAuditLog(UuidV7 ids, SecurityAuditLogRepository repository) {
        this.ids = ids;
        this.repository = repository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(AuditEntry entry) {
        switch (entry.action()) {
            case SIGN_IN, SIGN_IN_FAILED, PASSWORD_CHANGED ->
                throw new IllegalArgumentException("Account events require a source");
            default -> repository.insert(ids.generateId(), entry);
        }
    }
}
