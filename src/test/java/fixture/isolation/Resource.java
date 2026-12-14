package fixture.isolation;

public enum Resource {
    A_MEMBER("MEMBER_NOT_FOUND"),
    A_INVITATION("INVITATION_NOT_FOUND");
    public final String notFound;

    Resource(String code) {
        notFound = code;
    }
}
