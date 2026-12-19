package com.lalo.shared.internal.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.CursorQuery;
import com.lalo.shared.FieldViolation;
import jakarta.validation.ConstraintViolation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import tools.jackson.databind.exc.MismatchedInputException;

public final class ValidationErrors {
    private ValidationErrors() {}

    static ApiException body(List<FieldError> errors) {
        return ApiException.validation(
                errors.stream().map(ValidationErrors::fieldViolation).toList());
    }

    private static FieldViolation fieldViolation(FieldError error) {
        return error.contains(ConstraintViolation.class)
                ? violation(error.getField(), error.unwrap(ConstraintViolation.class))
                : invalidFormat(error.getField());
    }

    static ApiException parameters(HandlerMethodValidationException failure) {
        var errors = new ArrayList<FieldViolation>();
        for (var result : failure.getParameterValidationResults()) {
            for (var error : result.getResolvableErrors()) {
                if (error instanceof FieldError nested) {
                    errors.add(fieldViolation(nested));
                    continue;
                }
                var field = parameterName(result.getMethodParameter());
                if (field != null) {
                    errors.add(violation(field, result.unwrap(error, ConstraintViolation.class)));
                }
            }
        }
        return ApiException.validation(errors);
    }

    private static String parameterName(MethodParameter parameter) {
        var header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null && !header.name().isEmpty()) {
            return header.name();
        }
        var query = parameter.getParameterAnnotation(RequestParam.class);
        if (query != null && !query.name().isEmpty()) {
            return query.name();
        }
        return parameter.getParameterName();
    }

    private static FieldViolation violation(String field, ConstraintViolation<?> error) {
        if (error.getLeafBean() instanceof CursorQuery && field.equals("cursor")) {
            return invalidFormat(field);
        }
        var constraint =
                error.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        var reason =
                switch (constraint) {
                    case "NotBlank", "NullOrNotBlank" -> "NOT_BLANK";
                    case "NotNull" -> "NOT_NULL";
                    case "NotEmpty" -> "NOT_EMPTY";
                    case "Size", "CodePointLength", "CodePointRange" -> "SIZE";
                    case "Min" -> "MIN";
                    case "Max" -> "MAX";
                    case "Pattern" -> "PATTERN";
                    default -> "INVALID_FORMAT";
                };
        // Only use our validation bundle. Custom templates can interpolate the rejected value.
        var template = "{jakarta.validation.constraints." + constraint + ".message}";
        var message = !"INVALID_FORMAT".equals(reason) && template.equals(error.getMessageTemplate())
                ? error.getMessage()
                : "Use the correct format.";
        return new FieldViolation(field, reason, message);
    }

    public static ApiException missing(String field) {
        return ApiException.validation(List.of(new FieldViolation(field, "NOT_NULL", "Enter a value.")));
    }

    static ApiException malformed(HttpMessageNotReadableException failure) {
        if (failure.getCause() instanceof MismatchedInputException mismatch) {
            var field = new StringBuilder();
            for (var part : mismatch.getPath()) {
                if (part.getIndex() >= 0) {
                    field.append("[").append(part.getIndex()).append("]");
                } else if (part.getPropertyName() != null && !(part.from() instanceof Map)) {
                    if (!field.isEmpty()) {
                        field.append('.');
                    }
                    field.append(part.getPropertyName());
                } else {
                    return ApiException.validation(List.of());
                }
            }
            if (!field.isEmpty()) {
                return invalid(field.toString());
            }
        }
        return ApiException.validation(List.of());
    }

    public static ApiException invalid(String field) {
        return ApiException.validation(List.of(invalidFormat(field)));
    }

    private static FieldViolation invalidFormat(String field) {
        return new FieldViolation(field, "INVALID_FORMAT", "Use the correct format.");
    }
}
