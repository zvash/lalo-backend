package com.lalo.organizations.internal.invitation;

import java.net.URI;
import org.springframework.core.env.*;
import org.springframework.stereotype.Component;

@Component
class InvitationSettings {
    private final URI base;

    InvitationSettings(Environment env) {
        try {
            base = URI.create(env.getRequiredProperty("lalo.invitations.link-base"));
            if (base.getHost() == null
                    || base.getUserInfo() != null
                    || base.getQuery() != null
                    || base.getFragment() != null
                    || !("https".equalsIgnoreCase(base.getScheme())
                            || ("http".equalsIgnoreCase(base.getScheme())
                                    && env.acceptsProfiles(Profiles.of("local")))))
                throw new IllegalArgumentException();
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Invalid lalo.invitations.link-base");
        }
    }

    URI link(String token) {
        return URI.create(base + "#" + token);
    }
}
