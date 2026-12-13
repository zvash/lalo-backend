package com.lalo.identity;

import java.lang.annotation.*;

/** The handler needs this permission in the organization of the {orgId} path variable (TRD 12.3). */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresPermission {
    Permission value();
}
