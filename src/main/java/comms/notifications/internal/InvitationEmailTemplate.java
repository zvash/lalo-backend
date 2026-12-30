package comms.notifications.internal;

import comms.organizations.InvitationLink;
import comms.shared.ProductName;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import java.io.UnsupportedEncodingException;
import java.text.MessageFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ResourceBundle;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;

@org.springframework.stereotype.Component
@EnableConfigurationProperties(MailSettings.class)
record InvitationEmailTemplate(MailSettings settings, JavaMailSender sender, ProductName product) {
    private static final ResourceBundle TEXT = ResourceBundle.getBundle("messages", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern(
                    "d MMMM uuuu, HH:mm 'UTC'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    private static String safe(String name, String fallback) {
        // Check for disguised links without losing direction marks or emoji joiners in ordinary names.
        if (name == null || name.isBlank()) return fallback;
        var visible = name.replaceAll("\\p{Cf}", "");
        if (visible.matches("(?s).*[\\p{Cc}\\p{Zl}\\p{Zp}:/@。．｡].*") || visible.matches("(?s).*\\S[.]\\S.*"))
            return fallback;
        return name;
    }

    MimeMessage render(InvitationLink link, String id) {
        var message = sender.createMimeMessage();
        var team = safe(link.organizationName(), TEXT.getString("invitation.team"));
        var inviter = safe(link.inviterName(), TEXT.getString("invitation.inviter"));
        try {
            message.setFrom(new InternetAddress(settings.from(), product.value(), "UTF-8"));
            message.setRecipient(Message.RecipientType.TO, new InternetAddress(link.recipient(), true));
            Object[] fields = {product.value(), inviter, team, link.url(), DATE.format(link.expiresAt())};
            message.setSubject(MessageFormat.format(TEXT.getString("invitation.subject"), fields), "UTF-8");
            message.setText(MessageFormat.format(TEXT.getString("invitation.body"), fields), "UTF-8");
            message.setHeader("Message-ID", "<" + id + "@" + settings.messageIdDomain() + ">");
            return message;
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailPreparationException("Cannot prepare the invitation email.");
        }
    }
}
