package com.lalo.search.internal.store;

import com.lalo.search.internal.index.IndexKind;
import com.lalo.search.internal.index.IndexState;
import com.lalo.search.internal.index.RebuildStatus;
import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.OrgId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@NotTenantScoped(reason = "Index versions and rebuild progress cover every organization (TRD 7.2).")
public class IndexStateRepository {
    private static final String SELECT = """
            select index_name, current_version, rebuild_status, rebuild_cursor, updated_at
              from search.index_state
            """;

    private final JdbcClient jdbc;

    IndexStateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Read it for every event. A cached copy could miss the start of a rebuild and lose a write. */
    public IndexState find(IndexKind kind) {
        return jdbc.sql(SELECT + " where index_name = ?")
                .param(kind.key())
                .query(IndexStateRepository::row)
                .single();
    }

    public List<IndexState> all() {
        return jdbc.sql(SELECT + " order by index_name")
                .query(IndexStateRepository::row)
                .list();
    }

    /** Serializes every change to the versions and the alias of one index. Plain reads do not wait. */
    public IndexState lock(IndexKind kind) {
        return jdbc.sql(SELECT + " where index_name = ? for update")
                .param(kind.key())
                .query(IndexStateRepository::row)
                .single();
    }

    public void update(IndexKind kind, int currentVersion, RebuildStatus status, @Nullable OrgId cursor) {
        jdbc.sql("""
                update search.index_state
                   set current_version = ?, rebuild_status = ?, rebuild_cursor = ?, updated_at = clock_timestamp()
                 where index_name = ?
                """)
                .params(currentVersion, status.name(), cursor == null ? null : cursor.value(), kind.key())
                .update();
    }

    /** Always increasing, also across rollbacks. Draw it before reading the member that it describes (Q3). */
    public long nextDocumentVersion() {
        return jdbc.sql("select nextval('search.document_version')")
                .query(Long.class)
                .single();
    }

    private static IndexState row(ResultSet rs, int number) throws SQLException {
        var cursor = rs.getObject("rebuild_cursor", UUID.class);
        return new IndexState(
                IndexKind.valueOf(rs.getString("index_name").toUpperCase(java.util.Locale.ROOT)),
                rs.getInt("current_version"),
                RebuildStatus.valueOf(rs.getString("rebuild_status")),
                cursor == null ? null : new OrgId(cursor),
                rs.getTimestamp("updated_at").toInstant());
    }
}
