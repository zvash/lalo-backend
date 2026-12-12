package com.lalo.shared.internal.ratelimit;

import com.lalo.shared.RateLimited;
import com.lalo.shared.RateLimiter;
import com.lalo.shared.WebOrder;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RateLimitProperties.class)
class RateLimitConfiguration {
    @Bean
    BucketRateLimiter rateLimiter(
            RateLimitProperties settings, LettuceConnectionFactory connections, MeterRegistry meters) {
        return new BucketRateLimiter(settings, connections, meters, TimeMeter.SYSTEM_NANOTIME);
    }

    @Bean
    WebMvcConfigurer rateLimitWeb(RateLimitProperties settings, RateLimiter limiter) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new RateLimitInterceptor(settings, limiter))
                        .order(WebOrder.RATE_LIMIT);
            }
        };
    }

    @Bean
    SmartInitializingSingleton validateRateLimits(
            RateLimitProperties settings, List<RequestMappingHandlerMapping> mappings) {
        return () -> {
            for (var mapping : mappings) {
                for (var method : mapping.getHandlerMethods().values()) {
                    var limit = method.getMethodAnnotation(RateLimited.class);
                    if (limit != null) {
                        settings.requirePolicy(limit.value());
                    }
                }
            }
        };
    }
}
