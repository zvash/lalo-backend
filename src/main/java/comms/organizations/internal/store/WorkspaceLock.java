package comms.organizations.internal.store;

import comms.organizations.internal.invitation.*;
import comms.shared.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class WorkspaceLock {
    private final JdbcClient jdbc;

    WorkspaceLock(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean shared(WorkspaceId workspace) {
        return jdbc.sql("""
            select w.id from org.workspace w join org.organization o on o.id=w.org_id
            where w.id=? and w.status='ACTIVE' and o.status='ACTIVE' for share of w
            """)
                .param(workspace.value())
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    public Optional<OrgId> lock(WorkspaceId workspace) {
        return jdbc.sql("""
            select w.org_id from org.workspace w join org.organization o on o.id=w.org_id
            where w.id=? and w.status='ACTIVE' and o.status='ACTIVE' for no key update of w
            """)
                .param(workspace.value())
                .query(UUID.class)
                .optional()
                .map(OrgId::new);
    }

    public List<WorkspaceOffer> offered(OrgId org, UUID invitation) {
        return jdbc.sql("""
            select w.id,iw.role from org.invitation_workspace iw
            join org.workspace w on w.id=iw.workspace_id and w.org_id=iw.org_id
            where iw.org_id=? and iw.invitation_id=? and w.status='ACTIVE'
            order by w.id for no key update of w
            """)
                .params(org.value(), invitation)
                .query((r, n) -> new WorkspaceOffer(
                        new WorkspaceId(r.getObject(1, UUID.class)), InvitationRole.valueOf(r.getString(2))))
                .list();
    }
    // Include deleting workspaces so that exits cannot leave any active rows behind.
    public List<WorkspaceId> all(OrgId org) {
        return jdbc
                .sql("select id from org.workspace where org_id=? order by id for no key update")
                .param(org.value())
                .query(UUID.class)
                .list()
                .stream()
                .map(WorkspaceId::new)
                .toList();
    }
}
