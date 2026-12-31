package comms.identity.internal.access;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/** Shared by the runtime guard and the mapping checks. Match whole segments, including constrained variables. */
public final class OrganizationRoute {
    private static final Pattern WORKSPACE_ID = Pattern.compile("\\{workspaceId(?::.+)?}");
    private static final Pattern ORG_ID = Pattern.compile("\\{orgId(?::.+)?}");

    private OrganizationRoute() {}

    public static Optional<String> violation(String path, boolean annotated) {
        var segments = Arrays.stream(path.split("/")).filter(s -> !s.isEmpty()).toList();
        if (segments.size() > 2
                && segments.get(0).equals("v1")
                && segments.get(1).equals("orgs")) {
            if (!ORG_ID.matcher(segments.get(2)).matches())
                return Optional.of("must name the organization variable orgId");
            if (!annotated) return Optional.of("has no @RequiresPermission");
        }
        if (segments.size() > 2
                && segments.get(0).equals("v1")
                && segments.get(1).equals("workspaces")
                && annotated
                && WORKSPACE_ID.matcher(segments.get(2)).matches()) return Optional.empty();
        if (annotated && segments.stream().noneMatch(ORG_ID.asMatchPredicate()))
            return Optional.of("has @RequiresPermission but no {orgId}");
        return Optional.empty();
    }
}
