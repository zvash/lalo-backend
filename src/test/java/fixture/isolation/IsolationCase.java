package fixture.isolation;

import java.util.*;

public sealed interface IsolationCase {
    String key();

    Object body();

    record Tenant(String key, Map<String, Resource> resources, Object body, Map<String, String> query)
            implements IsolationCase {
        public Tenant {
            resources = Map.copyOf(resources);
            query = Map.copyOf(query);
        }

        public Tenant query(Map<String, String> sample) {
            return new Tenant(key, resources, body, sample);
        }

        public Tenant resource(String name, Resource resource) {
            var copy = new HashMap<>(resources);
            if (copy.put(name, resource) != null) throw new IllegalArgumentException("Duplicate resource");
            return new Tenant(key, copy, body, query);
        }

        public Tenant bodyResource(String pointer, Resource resource) {
            if (!pointer.matches("/[a-zA-Z0-9_]+(/0)?"))
                throw new IllegalArgumentException("Expected a field or first array element");
            return resource(pointer, resource);
        }

        public Tenant body(Object sample) {
            return new Tenant(key, resources, sample, query);
        }
    }

    record OwnData(String key, String reason, Check check, Object body) implements IsolationCase {
        public OwnData body(Object sample) {
            return new OwnData(key, reason, check, sample);
        }
    }

    record Token(String key, String reason, Check check, Object body) implements IsolationCase {}

    enum Check {
        PROFILE("GET /v1/me"),
        PATCH_PROFILE("PATCH /v1/me"),
        MY_WORKSPACES("GET /v1/me/workspaces"),
        MY_ORGS("GET /v1/orgs"),
        TICKET("POST /v1/realtime/tickets"),
        SLUG_CONFLICT("POST /v1/orgs"),
        PREVIEW("GET /v1/invitations/{token}"),
        MISMATCH("POST /v1/invitations/{token}/accept");
        final String route;

        Check(String route) {
            this.route = route;
        }
    }

    static Tenant tenant(String key) {
        return new Tenant(key, Map.of(), null, Map.of());
    }

    static OwnData ownData(String key, String reason, Check check) {
        return new OwnData(key, reason, check, null);
    }

    static Token token(String key, String reason, Check check) {
        return new Token(key, reason, check, null);
    }
}
