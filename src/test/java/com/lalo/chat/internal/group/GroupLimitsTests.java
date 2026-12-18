package com.lalo.chat.internal.group;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class GroupLimitsTests {
    @EnableConfigurationProperties(GroupLimits.class)
    static class Config {}

    @Test
    void limits() {
        var context = new ApplicationContextRunner().withUserConfiguration(Config.class);
        context.run(c -> assertThat(c.getBean(GroupLimits.class).maxMembers()).isEqualTo(100));
        for (int n : List.of(0, 1))
            context.withPropertyValues("lalo.chat.groups.max-members=" + n)
                    .run(c -> assertThat(c).hasFailed());
    }
}
