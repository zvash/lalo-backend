package comms.organizations.internal.profile;

import comms.identity.events.AccountEmailChanged;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class AccountEmailChangedListener {
    private final ProfileService profiles;

    AccountEmailChangedListener(ProfileService profiles) {
        this.profiles = profiles;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "organizations.apply-email-change")
    void on(AccountEmailChanged event) {
        profiles.applyEmail(event.userId(), event.newEmail(), event.emailVersion());
    }
}
