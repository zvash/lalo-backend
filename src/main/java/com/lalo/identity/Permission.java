package com.lalo.identity;
/** Organization-level permissions (TRD 12.3, PRD §8). Rights inside a group belong to Chat's GroupPolicy. */
public enum Permission {
    ORG_READ,
    ORG_UPDATE,
    ORG_UPDATE_SLUG,
    ORG_DELETE,
    MEMBER_INVITE,
    ADMIN_INVITE,
    INVITATION_MANAGE,
    MEMBER_ADD_DIRECT,
    MEMBER_DETAILS_READ,
    ROLE_CHANGE,
    MEMBER_REMOVE,
    ADMIN_REMOVE,
    OWN_NAMES_UPDATE,
    ORG_LEAVE,
    AUDIT_READ,
    CHAT_USE,
    SEARCH_USE
}
