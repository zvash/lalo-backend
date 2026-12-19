package com.lalo.chat.internal.group;

import com.lalo.chat.internal.store.*;
import com.lalo.organizations.events.MemberRemoved;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
class OrganizationExitListener {
    private final OrganizationExits exits;

    OrganizationExitListener(OrganizationExits exits) {
        this.exits = exits;
    }

    /** REMOVED, LEFT and ACCOUNT_DELETED alike (TRD 8.8 step 5). DMs never change (CHT-12). */
    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "chat.organization-exit")
    void on(MemberRemoved event) {
        exits.run(event);
    }
}
