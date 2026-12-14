package com.lalo;

import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import fixture.db.LockWaits;
import fixture.mail.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

class InvitationEmailIdempotencyIT extends InvitationMailSupport {
    @Autowired
    EventResubmissionJob job;

    @Autowired
    org.testcontainers.postgresql.PostgreSQLContainer db;

    @AfterEach
    void release() {
        sender.release();
        sender.failBefore(0);
        sender.failAfter(0);
    }

    @Test
    void duplicate() {
        create();
        publish();
        outcome("SENT", 1);
        publish();
        outcome("SENT", 1);
        log.recordFailure(owner.org, key(), "INVITATION", "LateFailure");
        outcome("SENT", 1);
        assertThat(box.messages(address).size()).isOne();
        assertThatThrownBy(() -> log.claim(new com.lalo.shared.OrgId(UUID.randomUUID()), key(), "INVITATION"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void simultaneous() {
        create();
        sender.hold();
        try {
            publish();
            await().until(() -> rows.jdbc()
                            .sql(
                                    "select count(*) from modulith.event_publication where serialized_event like ? and status='PROCESSING'")
                            .param("%" + id + "%")
                            .query(Integer.class)
                            .single()
                    == 1);
            publish();
            await().until(() -> LockWaits.count(db) > 0);
        } finally {
            sender.release();
        }
        outcome("SENT", 1);
        assertThat(box.messages(address).size()).isOne();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void retry(boolean after) {
        create();
        var sent = count("sent");
        var failed = count("failed");
        if (after) sender.failAfter(1);
        else sender.failBefore(1);
        publish();
        outcome("FAILED", 1);
        assertThat(count("sent")).isEqualTo(sent);
        assertThat(count("failed")).isEqualTo(failed + 1);
        assertThat(rows.jdbc()
                        .sql("select last_error from notify.email_log where dedupe_key=?")
                        .param(key())
                        .query(String.class)
                        .single())
                .isEqualTo("MailSendException");
        assertThat(offers.hash(id)).isNull();
        expect(owner.get(owner.path), 200);
        var first = box.messages(address);
        assertThat(first.size()).isEqualTo(after ? 1 : 0);
        if (after)
            error(owner.get("/v1/invitations/" + Mailbox.tokenIn(first.getFirst())), 404, "INVITATION_NOT_FOUND");
        job.resubmitFailedPublications();
        outcome("SENT", 2);
        var messages = box.messages(address);
        assertThat(messages.size()).isEqualTo(after ? 2 : 1);
        assertThat(messages.stream().map(m -> m.get("MessageID").asString())).doesNotHaveDuplicates();
        var statuses = messages.stream()
                .map(m -> owner.get("/v1/invitations/" + Mailbox.tokenIn(m))
                        .getStatusCode()
                        .value())
                .sorted()
                .toList();
        assertThat(statuses).isEqualTo(after ? List.of(200, 404) : List.of(200));
        assertThat(count("sent")).isEqualTo(sent + 1);
    }
}
