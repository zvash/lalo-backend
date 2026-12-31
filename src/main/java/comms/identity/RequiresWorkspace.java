package comms.identity;

import java.lang.annotation.*;

/** The handler needs this permission in the workspace of the {workspaceId} path variable (TRD 12.3). */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresWorkspace {
    WorkspacePermission value();
}
