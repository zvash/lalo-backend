package com.lalo.notifications.internal;

import com.lalo.notifications.internal.store.EmailLogRepository;
import com.lalo.notifications.internal.store.EmailLogRepository.Outcome;
import com.lalo.organizations.InvitationLinks;
import com.lalo.shared.*;
import java.util.UUID;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.annotation.*;

@org.springframework.stereotype.Service
class InvitationMailer {
    private final EmailLogRepository log;
    private final InvitationLinks links;
    private final InvitationEmailTemplate template;
    private final JavaMailSender sender;
    private final UuidV7 ids;
    private final EmailMetrics metrics;

    InvitationMailer(
            EmailLogRepository log,
            InvitationLinks links,
            InvitationEmailTemplate template,
            JavaMailSender sender,
            UuidV7 ids,
            EmailMetrics metrics) {
        this.log = log;
        this.links = links;
        this.template = template;
        this.sender = sender;
        this.ids = ids;
        this.metrics = metrics;
    }

    @Transactional(propagation = Propagation.MANDATORY) // the listener's transaction (F2)
    void send(OrgId org, UUID invitationId, int sendNumber) {
        var key = "invitation:" + invitationId + ":" + sendNumber;
        var claim = log.claim(org, key, "INVITATION");
        if (claim.isEmpty()) return; // already SENT or SKIPPED: nothing left to do
        var failure = new FailureRecorder(org, key, log, metrics); // afterCompletion(ROLLED_BACK) → recordFailure
        try {
            var link = links.issueLink(org, invitationId, sendNumber);
            if (link.isEmpty()) { // revoked, accepted, expired or replaced
                log.finish(org, claim.get(), Outcome.SKIPPED);
                return;
            }
            sender.send(template.render(
                    link.get(),
                    key.replace(':', '.') + "." + ids.generateId())); // throws on SMTP failure → rollback → retry
            log.finish(org, claim.get(), Outcome.SENT);
            metrics.sentAfterCommit();
        } catch (RuntimeException e) {
            failure.type(e.getClass().getSimpleName()); // type only, never the message
            throw e;
        }
    }
}
