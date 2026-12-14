/**
 * Authenticates end users and checks current organization membership before request replay and rate limits.
 * Organizations supplies the membership SPI from milestone 8. Until then all organizations are hidden.
 * Resource owners still enforce their own participation and ownership checks.
 *
 * <p>Call {@link com.lalo.identity.SecurityAuditLog#append} in the transaction that changes the resource.
 * Only Owners and Admins can read the last year of their organization's history. Keycloak account events
 * stay global. Identity imports them every minute and maintains UTC partitions at startup and daily.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Identity", allowedDependencies = "shared")
package com.lalo.identity;
