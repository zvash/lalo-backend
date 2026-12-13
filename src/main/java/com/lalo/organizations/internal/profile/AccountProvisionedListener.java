package com.lalo.organizations.internal.profile;

import com.lalo.identity.events.AccountProvisioned;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class AccountProvisionedListener {
    private final ProfileService profiles;

    AccountProvisionedListener(ProfileService profiles) {
        this.profiles = profiles;
    }

    @EventListener
    void on(AccountProvisioned event) {
        profiles.create(event);
    }
}
