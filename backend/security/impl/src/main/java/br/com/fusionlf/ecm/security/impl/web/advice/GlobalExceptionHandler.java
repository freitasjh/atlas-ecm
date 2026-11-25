package br.com.fusionlf.ecm.security.impl.web.advice;

import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.GrantNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.IdempotencyKeyReusedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.LastManageRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderInheritanceForbiddenException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.PersonalFolderNotShareableException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootBaselineRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootImmutableInheritanceException;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.commons.api.exceptions.CountedConflict;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.commons.api.exceptions.QuotaExceededException;
import br.com.fusionlf.ecm.commons.api.exceptions.RateLimitExceededException;
import br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException;
import br.com.fusionlf.ecm.document.api.exception.PersonalFolderImmutableException;
import br.com.fusionlf.ecm.document.api.exception.PersonalFolderMoveForbiddenException;
import br.com.fusionlf.ecm.document.api.exception.MetadataFilterFieldNotSearchableException;
import br.com.fusionlf.ecm.document.api.exception.MetadataFilterValueTypeMismatchException;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.TenantRequiredException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * ADR-018 anti-oracle body of {@code 404}. Every ACL absence - unknown node, other tenant,
     * missing READ, grant of another node - answers exactly the same payload as
     * {@code TenantResourceNotFoundException}, so no caller can distinguish existence from
     * permission. The literal is duplicated on purpose: any divergence between the two
     * {@code 404} bodies would be the oracle.
     */
    private static final String ACL_NOT_FOUND_MESSAGE = "Resource not found";

    /**
     * B8.1-fix etapa 3 (Y-5): bound of the path disclosed by the {@code unmapped_route} log. The
     * path is attacker-controlled, so it is not logged raw: an unauthenticated probe would
     * otherwise be able to write an arbitrarily long line into the security log (OWASP A04).
     */
    public static final int MAX_LOGGED_PATH_LENGTH = 120;

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Map<String, Object>> handleTooManyRequests(TooManyRequestsException ex) {
        return rateLimited(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), ex.getRetryAfterSeconds());
    }

    @ExceptionHandler(AccountLockedException.class)
    public ResponseEntity<Map<String, Object>> handleAccountLocked(AccountLockedException ex) {
        return rateLimited(HttpStatus.LOCKED, ex.getMessage(), ex.getRetryAfterSeconds());
    }

    @ExceptionHandler(TenantRequiredException.class)
    public ResponseEntity<Map<String, Object>> handleTenantRequired(TenantRequiredException ex) {
        HttpStatus status = HttpStatus.MULTIPLE_CHOICES;
        Map<String, Object> payload = body(ex.getMessage(), status.value());
        payload.put("companies", ex.getCompanies().stream()
                .map(option -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", option.getId());
                    item.put("status", option.getStatus() == null ? null : option.getStatus().name());
                    item.put("tradeName", option.getTradeName());
                    item.put("slug", option.getSlug());
                    return item;
                })
                .toList());
        return ResponseEntity.status(status).body(payload);
    }

    /**
     * ADR-018 step 1: structural payload violation. The machine code is the message, so the client
     * can branch on it without parsing free text. Never reserves an idempotency key and never
     * writes audit.
     */
    @ExceptionHandler(AclPayloadException.class)
    public ResponseEntity<Map<String, Object>> handleAclPayload(AclPayloadException ex) {
        return code(HttpStatus.BAD_REQUEST, ex.getCode());
    }

    /**
     * ADR-018 step 5: ACL semantics. Explicitly not {@code 400} and never {@code 406}; a handler
     * that folds this into the generic validation path would silently convert a semantic rejection
     * into a structural one.
     */
    @ExceptionHandler(AclSemanticException.class)
    public ResponseEntity<Map<String, Object>> handleAclSemantic(AclSemanticException ex) {
        return code(HttpStatus.UNPROCESSABLE_ENTITY, ex.getCode());
    }

    /** ADR-018 step 6: idempotency key reused with a different canonical fingerprint. */
    @ExceptionHandler(IdempotencyKeyReusedException.class)
    public ResponseEntity<Map<String, Object>> handleIdempotencyReused(IdempotencyKeyReusedException ex) {
        return code(HttpStatus.CONFLICT, IdempotencyKeyReusedException.CODE);
    }

    /** ADR-018 step 6: the node would be left without any MANAGE. */
    @ExceptionHandler(LastManageRequiredException.class)
    public ResponseEntity<Map<String, Object>> handleLastManage(LastManageRequiredException ex) {
        return code(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * BE-04b / RF-10: the tenant root's system-owned baseline cannot be removed or downgraded. The
     * same {@code 409} family and the same machine-coded body as {@code LAST_MANAGE_REQUIRED}.
     */
    @ExceptionHandler(RootBaselineRequiredException.class)
    public ResponseEntity<Map<String, Object>> handleRootBaselineRequired(RootBaselineRequiredException ex) {
        return code(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * BE-20 / SEC-07: a resource quota (first-level folders per member/tenant) was exceeded. Machine
     * coded so the client can explain the limit rather than retry blindly.
     */
    @ExceptionHandler(QuotaExceededException.class)
    public ResponseEntity<Map<String, Object>> handleQuotaExceeded(QuotaExceededException ex) {
        return code(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
    }

    /** BE-20 / SEC-07: fixed-window rate limit on collaborative root-folder creation. */
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<Map<String, Object>> handleRateLimitExceeded(RateLimitExceededException ex) {
        return code(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
    }

    /** ADR-018 step 3: a grant of another node answers exactly like a grant that does not exist. */
    @ExceptionHandler(GrantNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleGrantNotFound(GrantNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(body(ACL_NOT_FOUND_MESSAGE, HttpStatus.NOT_FOUND.value()));
    }

    /**
     * BE-02: the root's inheritance is immutable, and the literal is the one the document aggregate
     * already answers for a rename/move/delete of the root. Machine coded like every other ACL
     * answer, so a client branches on the field and not on a sentence.
     */
    @ExceptionHandler(RootImmutableInheritanceException.class)
    public ResponseEntity<Map<String, Object>> handleRootImmutableInheritance(
            RootImmutableInheritanceException ex) {
        return code(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    /**
     * C4 (ADR-022 rev.3): a personal area is not shareable. {@code 403} machine coded so the client
     * can explain the refusal instead of generic "forbidden".
     */
    @ExceptionHandler(PersonalFolderNotShareableException.class)
    public ResponseEntity<Map<String, Object>> handlePersonalNotShareable(PersonalFolderNotShareableException ex) {
        return code(HttpStatus.FORBIDDEN, PersonalFolderNotShareableException.CODE);
    }

    /**
     * F-03 (ADR-022 rev.3): the personal area cannot reopen inheritance. {@code 422} machine coded.
     */
    @ExceptionHandler(PersonalFolderInheritanceForbiddenException.class)
    public ResponseEntity<Map<String, Object>> handlePersonalInheritance(
            PersonalFolderInheritanceForbiddenException ex) {
        return code(HttpStatus.UNPROCESSABLE_ENTITY, PersonalFolderInheritanceForbiddenException.CODE);
    }

    /**
     * A1 (RF-07 / C5, ADR-022 rev.3): the personal folder ("Meus Documentos") is immutable — rename or
     * delete are refused with {@code 422}. Machine coded like the access-control refusals so the
     * frontend branches on the exact {@code code} field ({@code PERSONAL_FOLDER_IMMUTABLE}) instead of
     * parsing the message, in parity with {@link #handlePersonalInheritance}.
     */
    @ExceptionHandler(PersonalFolderImmutableException.class)
    public ResponseEntity<Map<String, Object>> handlePersonalFolderImmutable(PersonalFolderImmutableException ex) {
        return code(HttpStatus.UNPROCESSABLE_ENTITY, PersonalFolderImmutableException.CODE);
    }

    /**
     * A1 (RF-07 / C5, ADR-022 rev.3): the personal folder cannot be moved — {@code 422}
     * {@code PERSONAL_FOLDER_MOVE_FORBIDDEN}, machine coded for the same reason.
     */
    @ExceptionHandler(PersonalFolderMoveForbiddenException.class)
    public ResponseEntity<Map<String, Object>> handlePersonalFolderMoveForbidden(
            PersonalFolderMoveForbiddenException ex) {
        return code(HttpStatus.UNPROCESSABLE_ENTITY, PersonalFolderMoveForbiddenException.CODE);
    }

    @ExceptionHandler(BaseException.class)
    public ResponseEntity<Map<String, Object>> handleBase(BaseException ex) {
        HttpStatus status = resolveStatus(ex);
        Map<String, Object> payload = body(ex.getMessage(), status.value());
        if (ex instanceof UserInactiveException inactive) {
            payload.put("code", inactive.getCode());
        }
        // ADR-003 §3.6: the code is stable and equals the message; these exceptions deliberately
        // do not implement CodedException, so the generic branch below cannot add a second code.
        if (ex instanceof MetadataFilterFieldNotSearchableException) {
            payload.put("code", MetadataFilterFieldNotSearchableException.CODE);
        }
        if (ex instanceof MetadataFilterValueTypeMismatchException) {
            payload.put("code", MetadataFilterValueTypeMismatchException.CODE);
        }
        if (ex instanceof RootRepairRequiredException root) {
            // The stable root contract: `message` and `status` above are the literals this endpoint
            // has always returned, untouched. `code` names the family and `reason` names the cause,
            // and only this one exception contributes them - a plain infrastructure 503 stays
            // anonymous, because dressing every 5xx up as a root problem sends support looking at
            // provisioning when the database is simply down.
            payload.put("code", root.getCode());
            payload.put("reason", root.getReason() == null ? null : root.getReason().name());
        }
        if (ex instanceof CountedConflict counted) {
            payload.put(counted.countField(), counted.countValue());
        }
        // Spec §3.8 (C2/S-7): one generic branch serves every exception that declares a stable
        // `code` and its own extra keys (the four metadata codes included). It stays AFTER the
        // three handlers above on purpose: an exception implementing both shapes keeps the payload
        // those branches already built. The handler never names a `metadata` exception — that
        // dependency is forbidden by §1.2 — and `resolveStatus` is untouched, so the status still
        // comes from the exception itself.
        if (ex instanceof CodedException coded) {
            payload.put("code", coded.code());
            payload.putAll(coded.extraBody());
        }
        return ResponseEntity.status(status).body(payload);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("Validation error");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(message, HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraint(ConstraintViolationException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidationEx(ValidationException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleNotReadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body("Malformed request", HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParam(MissingServletRequestParameterException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(org.springframework.beans.TypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(org.springframework.beans.TypeMismatchException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(ConversionFailedException.class)
    public ResponseEntity<Map<String, Object>> handleConversionFailed(ConversionFailedException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST.value()));
    }

    @ExceptionHandler(org.springframework.web.multipart.support.MissingServletRequestPartException.class)
    public ResponseEntity<Map<String, Object>> handleMissingPart(org.springframework.web.multipart.support.MissingServletRequestPartException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body(ex.getMessage(), HttpStatus.BAD_REQUEST.value()));
    }

    /**
     * A mapping that does not exist is a client mistake, not a server failure. Without this
     * handler {@code NoResourceFoundException} (Spring 6) falls into {@link #handleUnexpected}
     * and a probe of {@code /internal/...} is reported as {@code 500}, which pollutes the security
     * log with server errors and breaks the {@code 404} (absent) vs {@code 500} (failure)
     * distinction that ADR-018 and the rest of the API depend on. The body is the same anti-oracle
     * literal as every other {@code 404}: no class name, no framework, no mapping table.
     *
     * <p>B8.1-fix etapa 3 (Y-5): the log line is bounded and sanitized, because the path is the one
     * value of this handler that an unauthenticated caller fully controls. A raw path would let a
     * probe flood the security log with an arbitrarily long line and forge log lines with an
     * embedded CR/LF (OWASP A04).</p>
     */
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNoResourceFound(
            org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        log.warn("unmapped_route method={} path={}", ex.getHttpMethod(), loggablePath(ex.getResourcePath()));
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(body(ACL_NOT_FOUND_MESSAGE, HttpStatus.NOT_FOUND.value()));
    }

    /**
     * B8.1-fix etapa 3 (Y-5): the only value of the request an unauthenticated caller fully controls
     * is its path, so it is disclosed only after three reductions: the query string is dropped (it
     * is not part of the anti-oracle answer and may carry anything), control characters are removed
     * (no {@code CR}/{@code LF} means no forged log line), and the remainder is capped at
     * {@value #MAX_LOGGED_PATH_LENGTH} characters with an explicit truncation marker - never a silent
     * cut, because a silently shortened path would misstate what was probed.
     */
    private String loggablePath(String resourcePath) {
        if (resourcePath == null) {
            return "";
        }
        String sanitized = resourcePath.replaceAll("[\\p{Cntrl}]", "");
        int queryStart = sanitized.indexOf('?');
        if (queryStart >= 0) {
            sanitized = sanitized.substring(0, queryStart);
        }
        if (sanitized.length() <= MAX_LOGGED_PATH_LENGTH) {
            return sanitized;
        }
        return sanitized.substring(0, MAX_LOGGED_PATH_LENGTH) + "...";
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception ex) {
        log.error("Unexpected error type={}", ex.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(body("Internal server error", HttpStatus.INTERNAL_SERVER_ERROR.value()));
    }

    private ResponseEntity<Map<String, Object>> rateLimited(HttpStatus status, String message, long retryAfterSeconds) {        Map<String, Object> payload = body(message, status.value());
        payload.put("retryAfterSeconds", retryAfterSeconds);
        return ResponseEntity.status(status)
                .header("Retry-After", String.valueOf(retryAfterSeconds))
                .body(payload);
    }

    private HttpStatus resolveStatus(BaseException ex) {
        if (ex.getHttpStatus() != null) {
            return ex.getHttpStatus();
        }
        if (ex instanceof ObjectNotFoundException) {
            return HttpStatus.NOT_FOUND;
        }
        if (ex instanceof DomainException) {
            return HttpStatus.BAD_REQUEST;
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private Map<String, Object> body(String message, int status) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", message);
        payload.put("status", status);
        return payload;
    }

    /** ADR-018 responses are machine coded: the code is both the message and the {@code code} field. */
    private ResponseEntity<Map<String, Object>> code(HttpStatus status, String code) {
        Map<String, Object> payload = body(code, status.value());
        payload.put("code", code);
        return ResponseEntity.status(status).body(payload);
    }
}
