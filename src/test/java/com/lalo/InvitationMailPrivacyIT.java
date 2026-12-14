package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.FreshLogging;
import fixture.mail.Mailbox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@ExtendWith({FreshLogging.class, OutputCaptureExtension.class})
@DirtiesContext
abstract class InvitationMailPrivacy extends InvitationMailSupport {
    @Autowired
    EventResubmissionJob job;

    @Test
    void sendFailureRetry(CapturedOutput output) {
        create();
        sender.failAfter(1);
        publish();
        outcome("FAILED", 1);
        var first = Mailbox.tokenIn(sender.text(address));
        job.resubmitFailedPublications();
        outcome("SENT", 2);
        var second = Mailbox.tokenIn(sender.text(address));
        assertThat(first.equals(second)).isFalse();
        assertThat(output.getAll()).doesNotContain(address, first, second);
    }
}

@TestPropertySource(properties = "logging.level.root=INFO")
class InvitationMailPrivacyIT extends InvitationMailPrivacy {}

@ActiveProfiles("local")
@TestPropertySource(properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
class LocalInvitationMailPrivacyIT extends InvitationMailPrivacy {}
