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
@Constraint(validatedBy = CodePointLength.Validator.class)
@Target({FIELD, METHOD, PARAMETER, TYPE_USE, ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface CodePointLength {
    int max();

    String message() default "{jakarta.validation.constraints.CodePointLength.message}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    // Spring creates a class-based proxy for this validator in the running application.
    class Validator implements ConstraintValidator<CodePointLength, String> {
        private int max;

        @Override
        public void initialize(CodePointLength constraint) {
            max = constraint.max();
        }

        @Override
        public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
            return value == null || Text.length(value) <= max;
        }
    }
}
