package com.lalo.notifications.internal;

import com.lalo.organizations.events.InvitationCreated;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class InvitationEmailListener {
    private final InvitationMailer mailer;

    InvitationEmailListener(InvitationMailer mailer) {
        this.mailer = mailer;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "notifications.send-invitation")
    void on(InvitationCreated event) {
        mailer.send(event.orgId(), event.invitationId(), 1);
    }
}
