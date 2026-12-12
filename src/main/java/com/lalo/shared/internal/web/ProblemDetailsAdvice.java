package com.lalo.shared.internal.web;

import static com.lalo.shared.CommonErrorCode.*;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
final class ProblemDetailsAdvice {
    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);
    private final ProblemFactory problems;

    ProblemDetailsAdvice(ProblemFactory problems) {
        this.problems = problems;
    }

    @ExceptionHandler(Exception.class)
    void handle(Exception failure, HttpServletRequest request, HttpServletResponse response) throws IOException {
        var problem =
                switch (failure) {
                    case ApiException api -> api;
                    case AuthenticationException ignored -> new ApiException(UNAUTHENTICATED);
                    case AccessDeniedException ignored -> new ApiException(FORBIDDEN);
                    case RequestRejectedException ignored -> new ApiException(VALIDATION_FAILED);
                    case MethodArgumentNotValidException body -> ValidationErrors.body(body.getFieldErrors());
                    case HandlerMethodValidationException params
                    when !params.isForReturnValue() -> ValidationErrors.parameters(params);
                    case HttpMessageNotReadableException json -> ValidationErrors.malformed(json);
                    case MethodArgumentTypeMismatchException mismatch -> ValidationErrors.invalid(mismatch.getName());
                    case TypeMismatchException ignored -> new ApiException(VALIDATION_FAILED);
                    case MissingServletRequestParameterException query ->
                        ValidationErrors.missing(query.getParameterName());
                    case MissingRequestHeaderException header -> ValidationErrors.missing(header.getHeaderName());
                    case ErrorResponse error -> {
                        var allow = error.getHeaders().getFirst(HttpHeaders.ALLOW);
                        if (allow != null) {
                            response.setHeader(HttpHeaders.ALLOW, allow);
                        }
                        yield new ApiException(forStatus(error.getStatusCode().value()));
                    }
                    default -> new ApiException(INTERNAL_ERROR);
                };
        if (problem.errorCode().httpStatus() >= 500) {
            log.error("Request failed with {}", failure.getClass().getName());
        }
        problems.write(request, response, problem);
    }

    static CommonErrorCode forStatus(int status) {
        return switch (status) {
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 413 -> PAYLOAD_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 429 -> RATE_LIMITED;
            default -> status >= 400 && status < 500 ? VALIDATION_FAILED : INTERNAL_ERROR;
        };
    }
}
