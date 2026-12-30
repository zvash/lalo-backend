package comms.notifications.internal;

import jakarta.mail.internet.InternetAddress;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("comms.mail")
@Validated
record MailSettings(String from, String messageIdDomain) {
    MailSettings {
        try {
            if (from == null || from.contains("\r") || from.contains("\n")) throw new IllegalArgumentException();
            var address = new InternetAddress(from, true);
            address.validate();
            if (!from.equals(address.getAddress())) throw new IllegalArgumentException();
        } catch (Exception invalid) {
            throw new IllegalArgumentException("Invalid comms.mail.from");
        }
        if (messageIdDomain == null || messageIdDomain.length() > 253)
            throw new IllegalArgumentException("Invalid comms.mail.message-id-domain");
        for (String label : messageIdDomain.split("\\.", -1))
            if (!label.matches("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"))
                throw new IllegalArgumentException("Invalid comms.mail.message-id-domain");
    }

    @Override
    public String toString() {
        return "MailSettings[redacted]";
    }
}
