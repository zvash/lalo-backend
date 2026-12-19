package com.lalo.notifications.internal;

import static org.assertj.core.api.Assertions.*;

import com.lalo.organizations.InvitationLink;
import java.net.URI;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class InvitationEmailTemplateTests {
    final InvitationEmailTemplate template = new InvitationEmailTemplate(
            new MailSettings("Lalo <no-reply@lalo.test>", "lalo.test"),
            new org.springframework.mail.javamail.JavaMailSenderImpl());

    InvitationLink link(String team, String inviter) {
        return new InvitationLink(
                URI.create("http://127.0.0.1:3000/invite#secret"),
                "ines@acme.test",
                team,
                inviter,
                Instant.parse("2026-12-21T09:30:00Z"));
    }

    @Test
    void plainText() throws Exception {
        var link = link("Acme Design", "Olivia Smith");
        var msg = template.render(link, "test");
        assertThat(msg.getSubject()).isEqualTo("Join Acme Design on Lalo");
        assertThat(msg.isMimeType("text/plain")).isTrue();
        assertThat(link.toString()).doesNotContain("secret", "ines");
        String text = (String) msg.getContent();
        assertThat(text).isEqualTo("""
Hello,

Olivia Smith invited you to join Acme Design on Lalo.

To see the invitation and join, open this link:
http://127.0.0.1:3000/invite#secret

The link works until 21 December 2026, 09:30 UTC.
Sign in with this email address to accept the invitation.

If you did not expect this email, you can ignore it.

Lalo
""");
        for (String line : text.lines().toList()) assertThat(line.split(" ")).hasSizeLessThanOrEqualTo(20);
    }

    @Test
    void untrustedNames() throws Exception {
        var msg = template.render(link("<b>", "Olivia"), "test");
        assertThat(msg.getContent().toString()).contains("<b>");
        for (String bad : java.util.List.of("acme.test", "https://example.com", "bad\nheader", "Acme。test")) {
            var neutral = template.render(link(bad, bad), "test");
            assertThat(neutral.getSubject()).isEqualTo("Join a team on Lalo");
            assertThat(neutral.getContent().toString())
                    .contains("A Lalo user invited you to join a team")
                    .doesNotContain(bad);
        }
    }

    @Test
    void languages() throws Exception {
        for (var sample : java.util.List.of(
                "سلام \u200fدنیا\u200f",
                "\u2067مرحبا\u2069 hello \u2066abc\u2069",
                "\u202bשלום\u202c 42",
                "👩‍💻 آرش",
                "۱\u200e۲")) {
            var email = template.render(link(sample, "DisplayCanary"), "test");
            assertThat(email.getContent().toString())
                    .contains("DisplayCanary invited you to join " + sample + " on Lalo.");
        }
    }
}
