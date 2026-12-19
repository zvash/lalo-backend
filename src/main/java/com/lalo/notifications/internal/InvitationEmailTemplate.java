package com.lalo.notifications.internal;

import com.lalo.organizations.InvitationLink;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;

@org.springframework.stereotype.Component
@EnableConfigurationProperties(MailSettings.class)
record InvitationEmailTemplate(MailSettings settings, JavaMailSender sender) {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern(
                    "d MMMM uuuu, HH:mm 'UTC'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    private static String safe(String name, String fallback) {
        // Check for disguised links without losing direction marks or emoji joiners in ordinary names.
        var visible = name.replaceAll("\\p{Cf}", "");
        if (visible.matches("(?s).*[\\p{Cc}\\p{Zl}\\p{Zp}:/@。．｡].*") || visible.matches("(?s).*\\S[.]\\S.*"))
            return fallback;
        return name;
    }

    MimeMessage render(InvitationLink link, String id) {
        var message = sender.createMimeMessage();
        var team = safe(link.organizationName(), "a team");
        var inviter = safe(link.inviterName(), "A Lalo user");
        try {
            message.setFrom(new InternetAddress(settings.from(), true));
            message.setRecipient(Message.RecipientType.TO, new InternetAddress(link.recipient(), true));
            message.setSubject("Join " + team + " on Lalo", "UTF-8");
            message.setText("""
 Hello,

 %s invited you to join %s on Lalo.

 To see the invitation and join, open this link:
 %s

 The link works until %s.
 Sign in with this email address to accept the invitation.

 If you did not expect this email, you can ignore it.

 Lalo
 """.formatted(inviter, team, link.url(), DATE.format(link.expiresAt())), "UTF-8");
            message.setHeader("Message-ID", "<" + id + "@" + settings.messageIdDomain() + ">");
            return message;
        } catch (MessagingException e) {
            throw new MailPreparationException("Cannot prepare the invitation email.");
        }
    }
}
