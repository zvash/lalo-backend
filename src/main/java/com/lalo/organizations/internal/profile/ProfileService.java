package com.lalo.organizations.internal.profile;

import com.lalo.identity.events.AccountProvisioned;
import com.lalo.organizations.internal.OrganizationsErrorCode;
import com.lalo.organizations.internal.store.UserProfileRepository;
import com.lalo.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ProfileService {
    private final UserProfileRepository profiles;

    ProfileService(UserProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void create(AccountProvisioned event) {
        if (!profiles.insert(
                event.userId(),
                event.email(),
                event.fullName(),
                ProfileDefaults.TIME_ZONE,
                ProfileDefaults.locale(event.locale()))) {
            throw new ApiException(OrganizationsErrorCode.PROFILE_EMAIL_CONFLICT);
        }
    }
}
