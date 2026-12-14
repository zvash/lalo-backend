package fixture.mail;

import jakarta.mail.internet.MimeMessage;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

public final class ControlledMailSender extends JavaMailSenderImpl {
    private final AtomicInteger sends = new AtomicInteger();

    public int sends() {
        return sends.get();
    }

    private final AtomicInteger before = new AtomicInteger(), after = new AtomicInteger();
    private volatile CountDownLatch gate = new CountDownLatch(0);
    private final ConcurrentMap<String, String> delivered = new ConcurrentHashMap<>();

    public void failBefore(int count) {
        before.set(count);
    }

    public void failAfter(int count) {
        after.set(count);
    }

    public void hold() {
        gate = new CountDownLatch(1);
    }

    public void release() {
        gate.countDown();
    }

    public String text(String address) {
        return delivered.get(address);
    }

    @Override
    public void send(MimeMessage message) {
        try {
            if (!gate.await(15, TimeUnit.SECONDS)) throw new MailSendException("Hold timed out");
            if (before.getAndUpdate(n -> Math.max(n - 1, 0)) > 0) throw new MailSendException("Before send");
            if (getHost() != null) super.send(message);
            delivered.put(message.getAllRecipients()[0].toString(), (String) message.getContent());
            sends.incrementAndGet();
            if (after.getAndUpdate(n -> Math.max(n - 1, 0)) > 0) throw new MailSendException("After send");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MailSendException("Interrupted");
        } catch (jakarta.mail.MessagingException | java.io.IOException e) {
            throw new MailSendException("Cannot record mail");
        }
    }
}
