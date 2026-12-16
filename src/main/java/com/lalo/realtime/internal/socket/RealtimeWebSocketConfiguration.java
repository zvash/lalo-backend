package com.lalo.realtime.internal.socket;

import com.lalo.realtime.internal.RealtimeProperties;
import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSocket
class RealtimeWebSocketConfiguration implements WebSocketConfigurer {
    private final RealtimeWebSocketHandler handler;
    private final TicketHandshakeInterceptor tickets;
    private final RealtimeHandshakeHandler handshake;
    private final RealtimeProperties settings;

    RealtimeWebSocketConfiguration(
            RealtimeWebSocketHandler handler,
            TicketHandshakeInterceptor tickets,
            RealtimeHandshakeHandler handshake,
            RealtimeProperties settings) {
        this.handler = handler;
        this.tickets = tickets;
        this.handshake = handshake;
        this.settings = settings;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/v1/realtime")
                .addInterceptors(tickets)
                .setHandshakeHandler(handshake)
                .setAllowedOrigins(settings.allowedOrigins().toArray(String[]::new));
    }

    @Bean
    static FilterRegistrationBean<UpgradeRequestFilter> upgradeRequestFilter() {
        var registration = new FilterRegistrationBean<>(new UpgradeRequestFilter());
        registration.addUrlPatterns("/v1/realtime");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }

    @Bean
    InitializingBean webSocketContainer(ServletContext context) {
        return () -> {
            // MVC-only test contexts have no Jakarta WebSocket container.
            if (context.getAttribute(ServerContainer.class.getName()) instanceof ServerContainer container) {
                int inbound = Math.toIntExact(settings.maxInboundMessage().toBytes());
                container.setDefaultMaxTextMessageBufferSize(inbound);
                container.setDefaultMaxBinaryMessageBufferSize(inbound);
                container.setDefaultMaxSessionIdleTimeout(0L);
            }
        };
    }
}
