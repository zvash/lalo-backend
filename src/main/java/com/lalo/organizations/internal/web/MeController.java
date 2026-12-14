package com.lalo.organizations.internal.web;

import com.lalo.identity.CurrentUser;
import com.lalo.organizations.internal.membership.MemberQueries;
import com.lalo.organizations.internal.profile.ProfileService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/v1/me", produces = MediaType.APPLICATION_JSON_VALUE)
class MeController {
    private final ProfileService profiles;

    private final MemberQueries members;

    MeController(ProfileService profiles, MemberQueries members) {
        this.members = members;
        this.profiles = profiles;
    }

    @GetMapping
    MeResponse get(CurrentUser me) {
        return MeResponse.of(profiles.require(me.userId()), members.all(me.userId()));
    }

    @PatchMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    MeResponse update(CurrentUser me, @Valid @RequestBody UpdateMeRequest request) {
        return MeResponse.of(profiles.update(me.userId(), request.changes()), members.all(me.userId()));
    }
}
