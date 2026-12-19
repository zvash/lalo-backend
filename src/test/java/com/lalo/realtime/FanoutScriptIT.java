package com.lalo.realtime;

import static org.assertj.core.api.Assertions.*;

import com.lalo.*;
import com.lalo.chat.events.*;
import com.lalo.realtime.internal.envelope.Envelopes;
import com.lalo.realtime.internal.fanout.*;
import com.lalo.realtime.internal.fanout.FanoutPublisher.*;
import com.lalo.shared.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({IsolatedPostgresTestConfiguration.class, ValkeyTestConfiguration.class})
@TestPropertySource(properties = "lalo.events.resubmission.cron=-")
class FanoutScriptIT {
    @MockitoBean
    JwtDecoder decoder;

    @Test
    void orderedBatchAndGate(
            @Autowired ChannelSubscriber channels,
            @Autowired FanoutPublisher publisher,
            @Autowired Envelopes envelopes,
            @Autowired org.springframework.data.redis.core.StringRedisTemplate redis)
            throws Exception {
        var a = new UserId(UUID.randomUUID());
        var b = new UserId(UUID.randomUUID());
        var org = new OrgId(UUID.randomUUID());
        var dm = new ConversationId(UUID.randomUUID());
        var people = List.of(a, b);
        var now = Instant.now();
        var id = UUID.randomUUID();
        var first = new LinkedBlockingQueue<String>();
        var second = new LinkedBlockingQueue<String>();
        var removeA = channels.subscribe(a, f -> first.add(f.type().wire()), ignored -> {});
        var removeB = channels.subscribe(b, f -> second.add(f.type().wire()), ignored -> {});
        try {
            var post = envelopes.posted(new MessagePosted(id, dm, org, 1, 1, a, people, "test", now));
            var edit = envelopes.edited(new MessageEdited(id, dm, org, 1, 2, people, "edit", now));
            var delete = envelopes.deleted(new MessageDeleted(id, dm, org, 1, 3, people, now));
            var batch = List.of(
                    new Frame(post, List.of(a)),
                    new Frame(delete, List.of()),
                    new Frame(edit, people),
                    new Frame(delete, List.of(b)));
            var gate = Gate.message(id, 3, true);
            assertThatIllegalArgumentException().isThrownBy(() -> publisher.publish(batch, gate));
            publisher.publish(List.of(), Gate.none());
            publisher.publish(batch, Gate.none());
            publisher.publish(delete, people, gate);
            publisher.publish(delete, people, gate);
            assertThat(first.poll(3, TimeUnit.SECONDS)).isEqualTo("message.created");
            assertThat(second.poll(3, TimeUnit.SECONDS)).isEqualTo("message.updated");
            assertThat(first.poll(3, TimeUnit.SECONDS)).isEqualTo("message.updated");
            for (var queue : List.of(first, second))
                assertThat(queue.poll(3, TimeUnit.SECONDS)).isEqualTo("message.deleted");
            assertThat(second.poll(3, TimeUnit.SECONDS)).isEqualTo("message.deleted");

            // Exercise the default group limit in one script, with a subscriber at each end.
            var full = new ArrayList<UserId>();
            full.add(a);
            while (full.size() < 99) full.add(new UserId(UUID.randomUUID()));
            full.add(b);
            publisher.publish(
                    List.of(new Frame(post, full), new Frame(edit, full), new Frame(delete, full)), Gate.none());
            for (var queue : List.of(first, second))
                for (var type : List.of("message.created", "message.updated", "message.deleted"))
                    assertThat(queue.poll(3, TimeUnit.SECONDS)).isEqualTo(type);

            // A list at the gate key makes Valkey reject GET before any publish.
            var broken = Gate.message(UUID.randomUUID(), 1, true);
            redis.opsForList().leftPush(broken.keys().getFirst(), "wrong type");
            assertThatIllegalStateException()
                    .isThrownBy(() -> publisher.publish(post, people, broken))
                    .withMessage("Realtime publishing is unavailable.");
            for (var queue : List.of(first, second))
                assertThat(queue.poll(300, TimeUnit.MILLISECONDS)).isNull();
        } finally {
            removeA.run();
            removeB.run();
        }
    }
}
