package com.lalo.identity.internal.audit;

import com.lalo.identity.internal.store.SecurityAuditLogRepository;
import com.lalo.shared.*;
import java.util.function.Function;
import org.springframework.stereotype.Service;

@Service
public class AuditLogReader {
    private final CursorCodec codec;
    private final SecurityAuditLogRepository repository;

    AuditLogReader(CursorCodec codec, SecurityAuditLogRepository repository) {
        this.codec = codec;
        this.repository = repository;
    }

    public <T> CursorPage<T> page(OrgId orgId, CursorQuery query, Function<AuditView, T> toDto) {
        var after = query.cursor() == null ? null : codec.decode(query.cursor(), AuditPosition.class);
        int limit = query.limitOrDefault();
        return CursorPage.fromLookahead(
                repository.page(orgId, after, limit + 1), limit, AuditView::position, toDto, codec);
    }
}
