package br.com.fusionlf.ecm.commons.api.tenant;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller (type) or handler method (method) as tenant-scoped.
 *
 * <p>Tenant-scoped routes require a resolved company context: a request without
 * {@code company_id} is rejected with a uniform 404 before the handler runs,
 * regardless of the caller's roles (ADR-015 — strict platform isolation).
 * Management-plane routes (company registration, authentication, public
 * registrations and health/actuator) must not carry this annotation.</p>
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface TenantScoped {
}
