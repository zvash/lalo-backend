package com.lalo.realtime.internal.socket;

import static com.lalo.realtime.internal.RealtimeErrorCode.REALTIME_UNAVAILABLE;
import static com.lalo.shared.CommonErrorCode.FORBIDDEN;
import static com.lalo.shared.CommonErrorCode.UNAUTHENTICATED;

import com.lalo.identity.AccountStatus;
import com.lalo.organizations.MemberDirectory;
import com.lalo.realtime.internal.RealtimeProperties;
import com.lalo.realtime.internal.ticket.TicketStore;
import com.lalo.shared.ApiException;
import com.lalo.shared.ProblemResponses;
import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

@Component
final class TicketHandshakeInterceptor implements HandshakeInterceptor {
    static final String USER = "realtime.user";
    private final SessionRegistry registry;
    private final TicketStore store;
    private final AccountStatus accounts;
    private final MemberDirectory directory;
    private final ProblemResponses problems;
    private final RealtimeHandshakeHandler lifecycle;
    private final List<String> origins;

    TicketHandshakeInterceptor(
            SessionRegistry registry,
            TicketStore store,
            AccountStatus accounts,
            MemberDirectory directory,
            ProblemResponses problems,
            RealtimeHandshakeHandler lifecycle,
            RealtimeProperties settings,
            Environment env) {
        this.registry = registry;
        this.store = store;
        this.accounts = accounts;
        this.directory = directory;
        this.problems = problems;
        this.lifecycle = lifecycle;
        origins = settings.allowedOrigins();
        for (String value : origins) {
            if (!valid(value, env.matchesProfiles("local"))) {
                throw new IllegalArgumentException("Invalid lalo.realtime.allowed-origins");
            }
        }
    }

    private static boolean valid(String value, boolean local) {
        try {
            var uri = URI.create(value);
            if (uri.getHost() == null
                    || uri.getRawUserInfo() != null
                    || uri.getPort() > 65535
                    || uri.getPort() == 0
                    || !value.equals(
                            uri.getScheme() + "://" + uri.getHost() + (uri.getPort() < 0 ? "" : ":" + uri.getPort())))
                return false;
            return local
                    ? List.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost())
                            && List.of("http", "https").contains(uri.getScheme())
                    : "https".equals(uri.getScheme());
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler handler,
            Map<String, Object> attributes) {
        var http = ((ServletServerHttpRequest) request).getServletRequest();
        var out = ((ServletServerHttpResponse) response).getServletResponse();
        var failure = ApiException.unavailable(REALTIME_UNAVAILABLE, Duration.ofSeconds(1));
        try {
            var supplied = Collections.list(http.getHeaders(HttpHeaders.ORIGIN));
            if (!supplied.isEmpty() && (supplied.size() != 1 || !origins.contains(supplied.getFirst()))) {
                failure = new ApiException(FORBIDDEN);
            } else if (lifecycle.isRunning() && registry.accepting()) {
                var values = http.getParameterValues("ticket");
                var result = store.redeem(
                        values != null && values.length == 1 && "GET".equals(http.getMethod()) ? values[0] : null);
                long checked = System.nanoTime();
                if (result instanceof TicketStore.Found(var user) && accounts.isActive(user)) {
                    attributes.put("accountChecked", checked);
                    attributes.put(USER, user);
                    attributes.put("realtime.organizations", directory.activeOrganizations(user));
                    return true;
                }
                if (!(result instanceof TicketStore.Unavailable)) failure = new ApiException(UNAUTHENTICATED);
            }
        } catch (RuntimeException ignored) {
            // Keep the 503. Spring wraps escaping failures with the full ticket URI.
        }
        problems.refuse(http, out, failure);
        return false;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception failure) {}
}
