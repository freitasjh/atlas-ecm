package br.com.fusionlf.ecm.document.impl.lookup;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * One {@link NodeSubject} resolution per request (SPEC §3.4.2 / {@code RNF-MR-01(b)}).
 *
 * <h2>Scope is the request, and the request is the thread's</h2>
 * <p>The memo lives in the request attributes of the current request, keyed
 * {@code atlas.acl.subject:{companyId}}. That is the request scope itself — not a bean holding a
 * map. A field on a singleton would be shared by every concurrent request and, worse, by every
 * tenant: the first request would answer the next one with someone else's subject. There is
 * <b>no static state</b> here for exactly that reason.</p>
 *
 * <h2>Why not {@code @Scope(SCOPE_REQUEST)}</h2>
 * <p>A request-scoped proxy throws {@code IllegalStateException} the moment it is touched outside
 * a bound request, and this contract says the opposite: without a request the resolution is simply
 * not cached and is delegated to the supplier. Delegating means the caller still works — unit
 * tests, scheduled work, any non-MVC entry point — so the storage has to be looked up per call,
 * which is what {@link RequestContextHolder} does. No scope is invented when none exists: with no
 * request bound, {@link RequestContextHolder#getRequestAttributes()} is {@code null} and the
 * supplier runs on every call.</p>
 *
 * <h2>Tenant isolation</h2>
 * <p>The key carries the {@code companyId}. A subject is tenant-scoped data, and a key without the
 * tenant would let two companies collide inside the same request. A {@code null} company cannot be
 * keyed and is never cached.</p>
 */
@Component
public class AclSubjectRequestCache {

    /** Key format frozen by SPEC §3.4.2. */
    public static final String KEY_PREFIX = "atlas.acl.subject:";

    public NodeSubject resolve(UUID companyId, Supplier<NodeSubject> supplier) {
        Objects.requireNonNull(supplier, "supplier must not be null");
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null || companyId == null) {
            return supplier.get();
        }
        String key = KEY_PREFIX + companyId;
        Object cached = attributes.getAttribute(key, RequestAttributes.SCOPE_REQUEST);
        if (cached instanceof NodeSubject subject) {
            return subject;
        }
        NodeSubject resolved = supplier.get();
        if (resolved != null) {
            attributes.setAttribute(key, resolved, RequestAttributes.SCOPE_REQUEST);
        }
        return resolved;
    }
}
