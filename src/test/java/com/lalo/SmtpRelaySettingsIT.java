package com.lalo;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.MountableFile;

class SmtpRelaySettingsIT {
    private ApplicationContextRunner context(GenericContainer<?> relay, String host, String password) {
        var yaml = new org.springframework.beans.factory.config.YamlPropertiesFactoryBean();
        yaml.setResources(new org.springframework.core.io.ClassPathResource("application.yaml"));
        var props = yaml.getObject();
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SslAutoConfiguration.class, MailSenderAutoConfiguration.class))
                .withPropertyValues(props.keySet().stream()
                        .map(Object::toString)
                        .filter(k -> k.startsWith("spring.mail."))
                        .map(k -> k + "=" + props.get(k))
                        .toArray(String[]::new))
                .withPropertyValues(
                        "spring.mail.host=" + host,
                        "spring.mail.port=" + relay.getMappedPort(1025),
                        "spring.mail.username=test",
                        "spring.mail.password=" + password,
                        "spring.mail.ssl.bundle=smtp",
                        "spring.ssl.bundle.pem.smtp.truststore.certificate=classpath:fixture/mail/smtp-test.crt");
    }

    @Test
    void relay() {
        var message = new SimpleMailMessage();
        message.setFrom("sender@acme.test");
        message.setTo("user@acme.test");
        message.setSubject("Test");
        message.setText("Test");
        try (var relay = new GenericContainer<>(TestImages.MAILPIT)
                .withExposedPorts(1025)
                .withCopyFileToContainer(
                        MountableFile.forClasspathResource("fixture/mail/smtp-test.crt", 0644), "/test.crt")
                .withCopyFileToContainer(
                        MountableFile.forClasspathResource("fixture/mail/smtp-test.key", 0644), "/test.key")
                .withEnv("MP_SMTP_TLS_CERT", "/test.crt")
                .withEnv("MP_SMTP_TLS_KEY", "/test.key")
                .withEnv("MP_SMTP_REQUIRE_STARTTLS", "true")
                .withEnv("MP_SMTP_AUTH", "test:test-only")) {
            relay.start();
            context(relay, "localhost", "test-only")
                    .run(c -> c.getBean(JavaMailSender.class).send(message));
            context(relay, "localhost", "wrong").run(c -> assertThatThrownBy(
                            () -> c.getBean(JavaMailSender.class).send(message))
                    .isInstanceOf(MailAuthenticationException.class));
            context(relay, "127.0.0.1", "test-only").run(c -> assertThatThrownBy(
                            () -> c.getBean(JavaMailSender.class).send(message))
                    .isInstanceOf(MailSendException.class));
        }
        try (var plain = new GenericContainer<>(TestImages.MAILPIT).withExposedPorts(1025)) {
            plain.start();
            context(plain, "localhost", "test-only").run(c -> assertThatThrownBy(
                            () -> c.getBean(JavaMailSender.class).send(message))
                    .isInstanceOf(MailSendException.class)
                    .hasStackTraceContaining("STARTTLS"));
        }
    }
}
