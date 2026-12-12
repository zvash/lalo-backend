package com.lalo.shared;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Require one UUID Idempotency-Key on this POST. The owning module must supply a Spring bean
 * that checks access before replay. The 24-hour Valkey cache is best effort (TRD §9.1).
 */
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Idempotent {
    String HEADER = "Idempotency-Key";

    Class<? extends ReplayAccess> replayAccess();
}
