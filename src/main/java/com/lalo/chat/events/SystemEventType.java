package com.lalo.chat.events;

public enum SystemEventType {
    GROUP_CREATED("groupCreated"),
    MEMBERS_ADDED("membersAdded"),
    MEMBER_REMOVED("memberRemoved"),
    MEMBER_LEFT("memberLeft"),
    MEMBER_LEFT_ORGANIZATION("memberLeftOrganization"),
    CREATOR_CHANGED("creatorChanged"),
    GROUP_RENAMED("groupRenamed");

    private final String apiName;

    SystemEventType(String apiName) {
        this.apiName = apiName;
    }

    /** The camelCase name shared by REST and Realtime. Stored values use the enum name. */
    public String apiName() {
        return apiName;
    }
}
