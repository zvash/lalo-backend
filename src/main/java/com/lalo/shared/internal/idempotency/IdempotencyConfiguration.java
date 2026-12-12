package com.lalo.shared.internal.idempotency;

import com.lalo.shared.WebOrder;
import com.lalo.shared.internal.web.TraceIds;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IdempotencyStore.Settings.class)
class IdempotencyConfiguration {
    @Bean
    IdempotencyStore idempotencyStore(
            StringRedisTemplate redis,
            ObjectMapper mapper,
            IdempotencyStore.Settings settings,
            MeterRegistry registry) {
        return new IdempotencyStore(redis, mapper, settings, registry);
    }

    @Bean
    FilterRegistrationBean<IdempotencyFilter> idempotencyFilter(IdempotencyStore store, ObjectMapper mapper) {
        var registration = new FilterRegistrationBean<>(new IdempotencyFilter(store, mapper));
        registration.setOrder(-50);
        return registration;
    }

    @Bean
    WebMvcConfigurer idempotencyWeb(IdempotencyStore store, BeanFactory beans, ObjectMapper mapper, TraceIds traceIds) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new IdempotencyInterceptor(store, beans, mapper, traceIds))
                        .order(WebOrder.IDEMPOTENCY);
            }
        };
    }
}
