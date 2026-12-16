package com.lalo.shared.internal.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.ProblemResponses;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import tools.jackson.databind.ObjectMapper;

@Component
class ProblemFactory implements ProblemResponses {
    private static final Pattern UUID = Pattern.compile("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final Pattern ID_VARIABLE = Pattern.compile("\\{(id|[a-zA-Z]+Id)\\}");

    private final ApiProperties api;
    private final TraceIds traceIds;
    private final ObjectMapper mapper;

    ProblemFactory(ApiProperties api, TraceIds traceIds, ObjectMapper mapper) {
        this.api = api;
        this.traceIds = traceIds;
        this.mapper = mapper;
    }

    @Override
    public void refuse(HttpServletRequest request, HttpServletResponse response, ApiException failure) {
        response.setStatus(failure.errorCode().httpStatus());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        try {
            write(request, response, failure);
        } catch (IOException | RuntimeException ignored) {
            // The handshake must still abort if the connection is already gone.
        }
    }

    void write(HttpServletRequest request, HttpServletResponse response, ApiException failure) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        var code = failure.errorCode();
        var problem = ProblemDetail.forStatus(code.httpStatus());
        problem.setType(api.problemTypeBase()
                .resolve(code.code().toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setTitle(code.title());
        problem.setDetail(failure.detail());
        boolean ticketRequest = request.getMethod().equals("POST")
                && request.getRequestURI().equals(request.getContextPath() + "/v1/realtime/tickets");
        if (!ticketRequest && hasSafePath(request)) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        problem.setProperty("code", code.code());
        problem.setProperty("traceId", traceIds.forRequest(request));
        failure.properties().forEach(problem::setProperty);

        // MVC fills a missing ProblemDetail.instance from the raw URL. Serialize directly to keep it
        // absent.
        var body = mapper.writeValueAsBytes(problem);
        response.resetBuffer();
        response.setStatus(code.httpStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        if (ticketRequest) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        }
        if (code.httpStatus() == 401 && !response.containsHeader(HttpHeaders.WWW_AUTHENTICATE)) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        var retry = failure.retryAfter();
        if (retry != null) {
            long seconds = retry.getSeconds() + (retry.getNano() == 0 ? 0 : 1);
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, seconds)));
        }
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    // Only echo literal route segments and canonical UUID identifiers. Tokens and wildcard matches
    // stay private.
    private static boolean hasSafePath(HttpServletRequest request) {
        if (request.getDispatcherType() == DispatcherType.ERROR
                || !(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE) instanceof HandlerMethod)
                || !(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String route)) {
            return false;
        }
        var segments = request.getRequestURI().split("/", -1);
        var template = route.split("/", -1);
        if (segments.length != template.length) {
            return false;
        }
        for (int i = 0; i < template.length; i++) {
            if (ID_VARIABLE.matcher(template[i]).matches()) {
                if (!UUID.matcher(segments[i]).matches()) {
                    return false;
                }
            } else if (template[i].contains("{") || !template[i].equals(segments[i])) {
                return false;
            }
        }
        return true;
    }
}
