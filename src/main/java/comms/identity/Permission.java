package comms.identity;
/** Common key for the grant table and API descriptions. Access checks require a scoped enum. */
public sealed interface Permission permits OrgPermission, WorkspacePermission {
    String name();
}
