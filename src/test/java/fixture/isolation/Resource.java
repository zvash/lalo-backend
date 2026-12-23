package fixture.isolation;

public enum Resource {
    A_CONVERSATION_FILTER(200, ""),
    A_USER_FILTER(200, ""),
    A_MESSAGE("MESSAGE_NOT_FOUND"),
    A_CONVERSATION("CONVERSATION_NOT_FOUND"),
    A_USER(422, "NOT_ACTIVE_MEMBERS"),
    A_GROUP_MEMBER("NOT_A_GROUP_MEMBER"),
    A_MEMBER("MEMBER_NOT_FOUND"),
    A_INVITATION("INVITATION_NOT_FOUND");
    public final String code;
    public final int status;

    Resource(String code) {
        this(404, code);
    }

    Resource(int status, String code) {
        this.status = status;
        this.code = code;
    }
}
