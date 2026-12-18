package com.lalo.chat.internal.group;

import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.junit.jupiter.api.*;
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
