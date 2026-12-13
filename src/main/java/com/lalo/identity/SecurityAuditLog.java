package com.lalo.identity;
/** Append-only security audit log (ID-13). Call inside the business transaction. */
public interface SecurityAuditLog {
    void append(AuditEntry entry);
}
