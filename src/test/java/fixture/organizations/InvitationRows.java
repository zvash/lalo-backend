package fixture.organizations;

import com.lalo.organizations.*;
import com.lalo.shared.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

public record InvitationRows(JdbcClient jdbc, TransactionTemplate tx, InvitationLinks links) {
    public UUID create(OrgId org, UserId owner, String email, String role) {
        return jdbc.sql(
                        "insert into org.invitation(id,org_id,email,role,invited_by,expires_at) values(uuidv7(),?,?,?,?,now()+interval '168 hours') returning id")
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
