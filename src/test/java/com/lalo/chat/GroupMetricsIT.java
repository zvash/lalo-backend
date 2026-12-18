package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "management.endpoints.web.exposure.include=health,metrics")
class GroupMetricsIT extends GroupFixture {
    @Autowired
    io.micrometer.core.instrument.MeterRegistry meters;

    @Test
    void committedCallsOnly() {
        var id = createGroup(a, b);
        addPeople(b, id, admin);
        addPeople(a, id, b);
        body(rename(a, id, "New"), 200);
        body(rename(a, id, "New"), 200);
        problem(rename(b, id, "Blocked"), 403, "NOT_GROUP_CREATOR");
        done(remove(a, id, admin.user.value()));
        done(leave(b, id));
        var metric = body(a.get("/actuator/metrics/lalo.group.change"), 200);
        var tags = metric.get("availableTags");
        assertThat(tags.size()).isOne();
        assertThat(tags.at("/0/tag").asString()).isEqualTo("type");
        assertThat(tags.at("/0/values").valueStream().map(n -> n.asString()).toList())
                .containsExactlyInAnyOrder("create", "add", "remove", "leave", "rename");
        assertThat(meters.timer("lalo.group.change", "type", "rename").count()).isEqualTo(2);
        assertThat(meters.timer("lalo.group.change", "type", "add").count()).isEqualTo(2);
    }
}
