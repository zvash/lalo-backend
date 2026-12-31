package comms.organizations.internal.store;

import comms.organizations.internal.invitation.*;
import comms.shared.*;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class InvitationRepository {
    private final JdbcClient jdbc;

    private final OrganizationLock locks;

    public boolean lock(OrgId org, UUID id) {
        return locks.invitation(org, id);
    }

    public InvitationRepository(JdbcClient jdbc, OrganizationLock locks) {
        this.locks = locks;
        this.jdbc = jdbc;
    }

    // Skip the newest rows that may stay in the window. The next one must expire for the batch to fit.
    public Optional<Instant> quotaOpens(OrgId org, Instant at, int remaining) {
        return jdbc.sql("""
    select created_at + interval '24 hours' from org.invitation
    where org_id=? and created_at > ?::timestamptz - interval '24 hours'
    order by created_at desc,id desc offset ? limit 1
    """)
                .params(org.value(), java.sql.Timestamp.from(at), remaining)
                .query(java.sql.Timestamp.class)
                .optional()
                .map(java.sql.Timestamp::toInstant);
    }

    public Optional<comms.organizations.InvitationLink> issue(
            OrgId org, UUID id, int send, byte[] hash, java.net.URI url) {
        return jdbc.sql("""

update org.invitation i set token_hash = :hash
from org.organization o, org.user_profile p
where i.id = :id and i.org_id = :org and o.id = i.org_id and p.user_id = i.invited_by
  and o.status = 'ACTIVE' and i.status = 'PENDING' and i.send_number = :send and i.expires_at > statement_timestamp()
returning i.email, o.name, p.full_name, i.expires_at

 """)
                .param("org", org.value())
                .param("id", id)
                .param("send", send)
                .param("hash", hash)
                .query((r, n) -> new comms.organizations.InvitationLink(
                        url,
                        r.getString(1),
                        r.getString(2),
                        r.getString(3),
                        r.getTimestamp(4).toInstant()))
                .optional();
    }

    private static final String MATCH = """
 select i.org_id,i.id,i.org_role,case when i.status='PENDING' and i.expires_at<=statement_timestamp() then 'EXPIRED' else i.status end,
 i.accepted_by,i.email=cast(:email as public.citext),o.name,p.full_name,i.expires_at
 from org.invitation i join org.organization o on i.org_id=o.id join org.user_profile p on p.user_id=i.invited_by
 where o.status='ACTIVE' and i.token_hash=:hash
 """;
    private static final org.springframework.jdbc.core.RowMapper<TokenMatch> TOKEN = (r, n) -> new TokenMatch(
            new OrgId(r.getObject(1, UUID.class)),
            r.getObject(2, UUID.class),
            InvitationRole.valueOf(r.getString(3)),
            InvitationStatus.valueOf(r.getString(4)),
            r.getObject(5, UUID.class),
            r.getBoolean(6),
            r.getString(7),
            r.getString(8),
            r.getTimestamp(9).toInstant());

    @NotTenantScoped(reason = "An invitation token identifies its own organization (ORG-05, ORG-06).")
    public Optional<TokenMatch> findByTokenHash(byte[] hash) {
        return jdbc.sql(MATCH)
                .param("email", "")
                .param("hash", hash)
                .query(TOKEN)
                .optional();
    }

    public Optional<TokenMatch> recheck(OrgId org, byte[] hash, String email) {
        return jdbc.sql(MATCH + " and i.org_id=:org")
                .param("org", org.value())
                .param("hash", hash)
                .param("email", email)
                .query(TOKEN)
                .optional();
    }

    public void markAccepted(OrgId org, UUID id, UserId user) {
        if (jdbc.sql(
                                "update org.invitation set status='ACCEPTED',accepted_by=?,accepted_at=statement_timestamp() where org_id=? and id=? and status='PENDING'")
                        .params(user.value(), org.value(), id)
                        .update()
                != 1) throw new IllegalStateException();
    }

    public Instant databaseTime(OrgId org) {
        return jdbc.sql("select clock_timestamp()")
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();
    }

    public void offer(OrgId org, UUID invitation, List<WorkspaceOffer> workspaces) {
        for (var offer : workspaces)
            jdbc.sql("insert into org.invitation_workspace(invitation_id,workspace_id,org_id,role) values(?,?,?,?)")
                    .params(
                            invitation,
                            offer.workspaceId().value(),
                            org.value(),
                            offer.role().name())
                    .update();
    }

    public boolean includesNewMember(OrgId org, List<String> addresses) {
        return jdbc.sql("""
            select count(*) from org.organization_member m join org.user_profile p using(user_id)
            where m.org_id=:org and m.status='ACTIVE' and lower(p.email::text collate "C") in (:emails)
            """)
                        .param("org", org.value())
                        .param("emails", addresses)
                        .query(Integer.class)
                        .single()
                < addresses.size();
    }

    public Set<String> activeMemberAddresses(OrgId org, List<String> addresses, List<WorkspaceOffer> workspaces) {
        return new HashSet<>(jdbc.sql("""
 select lower(p.email::text collate "C") from org.organization_member m join org.user_profile p on m.user_id=p.user_id
 where m.org_id=:org and m.status='ACTIVE' and lower(p.email::text collate "C") in (:emails)
 and (select count(*) from org.workspace_member wm where wm.org_id=m.org_id and wm.user_id=m.user_id
      and wm.status='ACTIVE' and wm.workspace_id in (:ids))=:size
 """.strip())
                .param("org", org.value())
                .param(
                        "ids",
                        workspaces.stream().map(w -> w.workspaceId().value()).toList())
                .param("size", workspaces.size())
                .param("emails", addresses)
                .query(String.class)
                .list());
    }

    public Map<String, InviteItem> livePending(OrgId org, List<String> addresses, Instant at) {
        var result = new HashMap<String, InviteItem>();
        jdbc.sql("""
 select email,id,expires_at from org.invitation where org_id=:org and status='PENDING'
 and expires_at>:at and email::text in (:addresses)
 """)
                .param("org", org.value())
                .param("at", java.sql.Timestamp.from(at))
                .param("addresses", addresses)
                .query((rs, n) -> new InviteItem(
                        rs.getString(1),
                        InviteItem.Result.ALREADY_INVITED,
                        rs.getObject(2, UUID.class),
                        rs.getTimestamp(3).toInstant()))
                .list()
                .forEach(item -> result.put(item.email(), item));
        return result;
    }

    public void expireStalePending(OrgId org, List<String> addresses, Instant at) {
        if (addresses.isEmpty()) return;
        jdbc.sql("""
 update org.invitation set status='EXPIRED',ended_at=:at where org_id=:org and status='PENDING'
 and expires_at<=:at and email::text in (:addresses)
 """)
                .param("org", org.value())
                .param("at", java.sql.Timestamp.from(at))
                .param("addresses", addresses)
                .update();
    }

    public InviteItem insert(UUID id, OrgId org, String email, InvitationRole role, UserId caller, Instant at) {
        var expires = at.plus(Duration.ofDays(7));
        jdbc.sql("""
 insert into org.invitation(id,org_id,email,org_role,invited_by,created_at,last_sent_at,expires_at)
 values(?,?,?,?,?,?,?,?)
 """)
                .params(
                        id,
                        org.value(),
                        email,
                        role.name(),
                        caller.value(),
                        java.sql.Timestamp.from(at),
                        java.sql.Timestamp.from(at),
                        java.sql.Timestamp.from(expires))
                .update();
        return new InviteItem(email, InviteItem.Result.INVITED, id, expires);
    }

    public List<InvitationView> page(
            OrgId org, @Nullable InvitationStatus status, @Nullable InvitationPosition after, int limit) {
        var sql = jdbc.sql("""
 select * from (select id,email,org_role,case when status='PENDING' and expires_at<=now() then 'EXPIRED' else status end as status,
 invited_by,created_at,last_sent_at,expires_at,accepted_at,accepted_by from org.invitation where org_id=:org) offers
 where true
 """ + (status == null ? "" : " and status=:status")
                        + (after == null ? "" : " and (created_at,id)<(:at,:id)")
                        + " order by created_at desc,id desc limit :limit")
                .param("org", org.value())
                .param("limit", limit);
        if (status != null) sql.param("status", status.name());
        if (after != null)
            sql.param("at", java.sql.Timestamp.from(after.createdAt())).param("id", after.id());
        return sql.query(VIEW).list();
    }

    private static final org.springframework.jdbc.core.RowMapper<InvitationView> VIEW = (rs, n) -> new InvitationView(
            rs.getObject(1, UUID.class),
            rs.getString(2),
            InvitationRole.valueOf(rs.getString(3)),
            InvitationStatus.valueOf(rs.getString(4)),
            rs.getObject(5, UUID.class),
            rs.getTimestamp(6).toInstant(),
            rs.getTimestamp(7).toInstant(),
            rs.getTimestamp(8).toInstant(),
            rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant(),
            rs.getObject(10, UUID.class));

    public Optional<StoredInvitation> stored(OrgId org, UUID id) {
        return jdbc.sql("select org_role,status,send_number,last_sent_at from org.invitation where org_id=? and id=?")
                .params(org.value(), id)
                .query((r, n) -> new StoredInvitation(
                        InvitationRole.valueOf(r.getString(1)),
                        InvitationStatus.valueOf(r.getString(2)),
                        r.getInt(3),
                        r.getTimestamp(4).toInstant()))
                .optional();
    }

    public InvitationView restart(OrgId org, UUID id, Instant at) {
        return jdbc.sql("""
 update org.invitation set send_number=send_number+1,token_hash=null,last_sent_at=?,expires_at=?
 where org_id=? and id=? and status='PENDING'
 returning id,email,org_role,status,invited_by,created_at,last_sent_at,expires_at,accepted_at,accepted_by
 """)
                .params(
                        java.sql.Timestamp.from(at),
                        java.sql.Timestamp.from(at.plus(Duration.ofDays(7))),
                        org.value(),
                        id)
                .query(VIEW)
                .single();
    }

    public void revoke(OrgId org, UUID id) {
        if (jdbc.sql(
                                "update org.invitation set status='REVOKED',ended_at=statement_timestamp() where org_id=? and id=? and status='PENDING'")
                        .params(org.value(), id)
                        .update()
                != 1) throw new IllegalStateException();
    }
}
