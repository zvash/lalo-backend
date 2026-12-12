package com.lalo.shared.internal.web;

import com.lalo.shared.UuidV7;
import java.security.SecureRandom;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class IdConfiguration {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    UuidV7 idGenerator(Clock clock) {
        return new UuidV7(clock, new SecureRandom());
    }
}
