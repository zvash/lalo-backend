package com.lalo.chat;

import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.lalo.chat.internal.group.OrganizationExits;
import org.springframework.modulith.events.*;
import org.springframework.modulith.events.core.EventPublicationRepository;

public record ExitCleanupHold(
        OrganizationExits exits, FailedEventPublications failed, EventPublicationRepository publications) {
    public ExitCleanupHold {
        exits = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(exits);
    }

    public void fail() {
        doThrow(new IllegalStateException("Cleanup held")).when(exits).run(any());
    }

    public void resume() {
        reset(exits);
        await().pollDelay(java.time.Duration.ZERO).until(() -> {
            if (publications.countByStatus(EventPublication.Status.FAILED) > 0)
                failed.resubmit(ResubmissionOptions.defaults().withMinAge(java.time.Duration.ZERO));
            return publications.findIncompletePublications().isEmpty();
        });
    }
}
