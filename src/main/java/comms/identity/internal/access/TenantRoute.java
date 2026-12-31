package comms.identity.internal.access;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/** Shared by the runtime guard and the mapping checks. Match whole segments, including constrained variables. */
public final class TenantRoute {
    private static final Pattern WORKSPACE_ID = Pattern.compile("\\{workspaceId(?::.+)?}");
    private static final Pattern ORG_ID = Pattern.compile("\\{orgId(?::.+)?}");

    private TenantRoute() {}

    public static Optional<String> violation(String path, boolean org, boolean workspace) {
        var segments = Arrays.stream(path.split("/")).filter(s -> !s.isEmpty()).toList();
        if (org && workspace) return Optional.of("has both tenant annotations");
        if (segments.size() > 2 && segments.get(0).equals("v1")) {
            var variable = segments.get(2);
            if (segments.get(1).equals("orgs")) {
                if (!ORG_ID.matcher(variable).matches())
                    return Optional.of("must name the organization variable orgId");
                if (!org) return Optional.of("has no @RequiresOrg");
            } else if (segments.get(1).equals("workspaces")) {
                if (!WORKSPACE_ID.matcher(variable).matches())
                    return Optional.of("must name the workspace variable workspaceId");
                if (!workspace) return Optional.of("has no @RequiresWorkspace");
            }
        }
        if (!org && !workspace) return Optional.empty();
        boolean hasOrg = segments.stream().anyMatch(ORG_ID.asMatchPredicate());
        boolean hasWorkspace = segments.stream().anyMatch(WORKSPACE_ID.asMatchPredicate());
        if (org != hasOrg) return Optional.of(org ? "has @RequiresOrg but no {orgId}" : "has no @RequiresOrg");
        if (workspace != hasWorkspace)
            return Optional.of(workspace ? "has @RequiresWorkspace but no {workspaceId}" : "has no @RequiresWorkspace");
        return Optional.empty();
    }
}
