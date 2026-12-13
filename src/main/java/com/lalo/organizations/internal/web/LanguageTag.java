package com.lalo.organizations.internal.web;

import static java.lang.annotation.ElementType.*;

import com.lalo.organizations.internal.profile.ProfileDefaults;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

@Documented
@Constraint(validatedBy = LanguageTag.Validator.class)
@Target({FIELD, METHOD, PARAMETER, TYPE_USE, ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@interface LanguageTag {

    String message() default "Use the correct format.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    // Spring creates a class-based proxy for this validator in the running application.
    class Validator implements ConstraintValidator<LanguageTag, String> {
        @Override
        public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
            return value == null || ProfileDefaults.canonicalLocale(value) != null;
        }
    }
}
