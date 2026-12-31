package fixture.isolation;

import fixture.isolation.IsolationCase.*;
import java.util.*;

public record IsolationCatalog(List<IsolationCase> cases) {
    public static IsolationCatalog of(IsolationCase... entries) {
        return new IsolationCatalog(List.of(entries));
    }

    public List<String> findings(ApiDocument doc) {
        var issues = new ArrayList<>(doc.problems);
        var seen = new HashSet<String>();
        for (var entry : cases) {
            String key = entry.key();
            if (!seen.add(key)) issues.add(key + ": duplicate isolation case.");
            var op = doc.get(key);
            if (op == null) {
                issues.add("The isolation case for " + key + " matches no operation. Remove it.");
                continue;
            }
            if (op.tenant() != (entry instanceof Tenant))
                issues.add(key + (op.tenant() ? " has a tenant ID and needs a tenant case." : " has no tenant ID."));
            if (op.anonymous() && !(entry instanceof Token))
                issues.add(key + " is public and needs a token case with a reason.");
            for (var p : op.parameters())
                if (p.in().equals("path")
                        && !p.format().equals("uuid")
                        && !(entry instanceof Token && p.name().equals("token")))
                    issues.add(key + ": add a resource kind or a token case.");
            if (entry instanceof Tenant t) {
                for (var parameter : op.parameters())
                    if (parameter.in().equals("query")
                            && parameter.required()
                            && !t.resources().containsKey(parameter.name())
                            && t.query().getOrDefault(parameter.name(), "").isBlank())
                        issues.add(key + ": missing query sample for " + parameter.name());
                for (var name : t.query().keySet())
                    if (op.parameters().stream()
                            .noneMatch(p -> p.in().equals("query") && p.name().equals(name)))
                        issues.add(key + ": unknown query sample.");
                var names = new HashSet<String>();
                for (var p : op.resources()) {
                    if (!names.add(p.name()) || !t.resources().containsKey(p.name()))
                        issues.add(key + ": choose a Resource for " + p.name() + ".");
                }
                try {
                    for (String pointer : doc.bodyResources(op)) {
                        names.add(pointer);
                        if (!t.resources().containsKey(pointer))
                            issues.add(key + ": choose a Resource for " + pointer + ".");
                        String value = ApiDocument.JSON
                                .valueToTree(t.body())
                                .at(pointer)
                                .asString("");
                        if (!UUID.fromString(value).toString().equalsIgnoreCase(value))
                            issues.add(key + ": invalid body UUID.");
                    }
                } catch (IllegalArgumentException ex) {
                    issues.add(key + ": invalid body resource or schema.");
                }
                if (!names.containsAll(t.resources().keySet())) issues.add(key + ": remove unused resources.");
            } else {
                var check = entry instanceof Token t ? t.check() : ((OwnData) entry).check();
                String reason = entry instanceof Token t ? t.reason() : ((OwnData) entry).reason();
                if (reason == null
                        || reason.isBlank()
                        || check == null
                        || !check.route.equals(key)
                        || (entry instanceof Token) != op.has("token")
                        || !op.resources().isEmpty()) issues.add(key + ": supply a reason and a check.");
            }
            if ((op.bodyRequired() || entry.body() != null) && (entry.body() == null || !doc.valid(op, entry.body()))) {
                String ref = op.schema().path("$ref").asString("request schema");
                issues.add(key + ": the sample body does not match " + ref.substring(ref.lastIndexOf('/') + 1) + ".");
            }
        }
        for (var op : doc.operations())
            if (!seen.contains(op.key())) {
                String factory = op.tenant() ? "tenant" : op.has("token") ? "token" : "ownData";
                issues.add("No isolation case for " + op.key() + ". Add " + factory + "(\"" + op.key()
                        + "\") to TenantIsolationCatalog (TRD 12.4).");
            }
        return issues;
    }
}
