package com.lalo;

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
        assertThat(mail.at("/From/Address").asString()).isEqualTo("no-reply@lalo.test");
        assertThat(mail.get("Subject").asString()).isEqualTo("Join Fixture on Lalo");
        assertThat(mail.get("MessageID").asString())
                .startsWith("invitation." + id + ".1.")
                .endsWith("@lalo.test");
        assertThat(count("sent")).isEqualTo(sent + 1);
        var path = "/v1/invitations/" + Mailbox.tokenIn(mail);
        expect(owner.client.get().uri(path).retrieve().toEntity(String.class), 200);
        expect(guest.send("POST", path + "/accept", null, null), 200);
        assertThat(expect(guest.get(owner.path), 200).path("role").asString()).isEqualTo("MEMBER");
        assertThat(expect(owner.get(owner.path + "/members"), 200).path("items"))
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
}
