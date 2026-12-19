package com.lalo.shared;

import static java.lang.annotation.ElementType.*;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** Limits normalized text to a number of Unicode code points. Use @NotBlank for required fields. */
@Documented
@Constraint(validatedBy = CodePointRange.Validator.class)
@Target({FIELD, METHOD, PARAMETER, TYPE_USE, ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface CodePointRange {
    int min();

    int max();

    String message() default "{jakarta.validation.constraints.CodePointRange.message}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    // Spring creates a class-based proxy for this validator in the running application.
    class Validator implements ConstraintValidator<CodePointRange, String> {
        private int min, max;

        @Override
        public void initialize(CodePointRange constraint) {
            min = constraint.min();
            max = constraint.max();
        }

        @Override
        public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
            if (value == null || value.isEmpty()) return true;
            int length = Text.length(value);
            return length >= min && length <= max;
        }
    }
}
