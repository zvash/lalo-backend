package fixture.mail;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;

@TestConfiguration(proxyBeanMethods = false)
public class MailTestConfiguration {
    @Bean
    @Primary
    ControlledMailSender controlledMailSender(org.springframework.beans.factory.ObjectProvider<Mailbox> relay) {
        var sender = new ControlledMailSender();
        relay.ifAvailable(box -> {
            sender.setHost(box.getHost());
            sender.setPort(box.getMappedPort(1025));
        });
        return sender;
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Relay {
        @Bean
        Mailbox mailbox() {
            return new Mailbox();
        }
    }
}
