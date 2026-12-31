package fixture.organizations;

import comms.organizations.*;
import comms.shared.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

public record InvitationRows(JdbcClient jdbc, TransactionTemplate tx, InvitationLinks links) {
    public UUID create(OrgId org, UserId owner, String email, String role) {
        return jdbc.sql(
                        "with i as (insert into org.invitation(id,org_id,email,org_role,invited_by,expires_at) values(uuidv7(),?,?,?,?,now()+interval '168 hours') returning id, org_id, org_role) insert into org.invitation_workspace(invitation_id,workspace_id,org_id,role) select i.id,w.id,i.org_id,i.org_role from i join org.workspace w using(org_id) order by w.created_at,w.id limit 1 returning invitation_id")
                .params(org.value(), email, role, owner.value())
                .query(UUID.class)
                .single();
    }

    public Optional<InvitationLink> issue(OrgId org, UUID id, int send) {
        return tx.execute(s -> links.issueLink(org, id, send));
    }

    public String path(OrgId org, UUID id) {
        return "/v1/invitations/" + issue(org, id, 1).orElseThrow().url().getFragment();
    }

    public void expire(UUID id) {
        jdbc.sql(
                        "update org.invitation set last_sent_at=now()-interval '169 hours',expires_at=now()-interval '1 hour' where id=?")
                .param(id)
                .update();
    }

    public void revoke(UUID id) {
        jdbc.sql("update org.invitation set status='REVOKED',ended_at=now() where id=?")
                .param(id)
                .update();
    }

    public byte[] hash(UUID id) {
        return jdbc.sql("select token_hash from org.invitation where id=?")
                .param(id)
                .query(byte[].class)
                .optional()
                .orElse(null);
    }

    public String status(UUID id) {
        return jdbc.sql("select status from org.invitation where id=?")
                .param(id)
                .query(String.class)
                .single();
    }
}
