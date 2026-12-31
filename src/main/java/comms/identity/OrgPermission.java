package comms.identity;

public enum OrgPermission implements Permission {
    ORG_READ,
    ORG_UPDATE,
    ORG_UPDATE_SLUG,
    ORG_DELETE,
    MEMBER_INVITE,
    ADMIN_INVITE,
    INVITATION_MANAGE,
    MEMBER_ADD_DIRECT,
    AUDIT_READ
}
