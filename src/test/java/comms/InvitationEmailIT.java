package comms;

import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import fixture.mail.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.*;

class InvitationEmailIT extends InvitationMailSupport {
    @Test
    void emailAndAccept() {
        var guest = new OrgRequests(port);
        address = guest.token.substring(5) + "@probe.test";
        double sent = count("sent");
        var result = expect(
                owner.send(
                        "POST",
                        owner.path + "/invitations",
                        Map.of("role", "MEMBER", "emails", List.of(address)),
                        UUID.randomUUID()),
                200);
        id = UUID.fromString(result.at("/items/0/invitationId").asString());
        outcome("SENT", 1);
        var messages = box.messages(address);
        assertThat(messages.size()).isOne();
        var mail = messages.getFirst();
        assertThat(mail.at("/From/Name").asString()).isEqualTo("Zebra");
        assertThat(mail.at("/From/Address").asString()).isEqualTo("no-reply@app.test");
        assertThat(mail.get("Subject").asString()).isEqualTo("Join Fixture on Zebra");
        assertThat(mail.get("MessageID").asString())
                .startsWith("invitation." + id + ".1.")
                .endsWith("@app.test");
        assertThat(count("sent")).isEqualTo(sent + 1);
        var path = "/v1/invitations/" + Mailbox.tokenIn(mail);
        expect(owner.client.get().uri(path).retrieve().toEntity(String.class), 200);
        expect(guest.send("POST", path + "/accept", null, null), 200);
        assertThat(expect(guest.get(owner.path), 200).path("role").asString()).isEqualTo("MEMBER");
        assertThat(expect(owner.get(owner.workspacePath + "/members"), 200).path("items"))
                .hasSize(2);
    }

    @Test
    void obsolete() {
        create();
        offers.revoke(id);
        publish();
        outcome("SKIPPED", 1);
        log.recordFailure(owner.org, key(), "INVITATION", "LateFailure");
        outcome("SKIPPED", 1);
        create();
        rows.jdbc()
                .sql("update org.invitation set send_number=2 where id=?")
                .param(id)
                .update();
        publish();
        outcome("SKIPPED", 1);
        assertThat(box.messages(address).size()).isZero();
    }

    @Test
    void resendAndDuplicate(
            @org.springframework.beans.factory.annotation.Autowired
                    org.testcontainers.postgresql.PostgreSQLContainer db) {
        create();
        var old = offers.path(owner.org, id);
        offers.expire(id);
        var event = new comms.organizations.events.InvitationResent(id, owner.org, owner.user, 2);
        sender.hold();
        try {
            expect(owner.send("POST", owner.path + "/invitations/" + id + "/resend", null, UUID.randomUUID()), 200);
            org.awaitility.Awaitility.await()
                    .until(() -> rows.jdbc()
                                    .sql(
                                            "select count(*) from modulith.event_publication where serialized_event like ? and status='PROCESSING'")
                                    .param("%" + id + "%")
                                    .query(Integer.class)
                                    .single()
                            == 1);
            probe.publish(event);
            org.awaitility.Awaitility.await().until(() -> fixture.db.LockWaits.count(db) > 0);
        } finally {
            sender.release();
        }
        publish();
        outcome("SKIPPED", 1);
        probe.publish(event);
        outcome("SKIPPED", 1);
        assertThat(rows.jdbc()
                        .sql("select status||attempts from notify.email_log where dedupe_key=?")
                        .param("invitation:" + id + ":2")
                        .query(String.class)
                        .single())
                .isEqualTo("SENT1");
        var messages = box.messages(address);
        assertThat(messages.size()).isOne();
        var next = "/v1/invitations/" + Mailbox.tokenIn(messages.getFirst());
        assertThat(next.equals(old)).isFalse();
        expect(owner.get(next), 200);
        expect(owner.get(old), 404);
    }
}
