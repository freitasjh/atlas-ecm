package br.com.fusionlf.ecm.identity.api.specification;

import br.com.fusionlf.ecm.identity.api.domain.UserStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * Stub specification for User — full JPA Specification lives in impl.
 * Provides filter contract without coupling api to JPA (impl will adapt).
 */
public final class UserSpecification {

    private UserSpecification() {
    }

    public static UserSpecification of() {
        return new UserSpecification();
    }

    public record Filter(
            String emailContains,
            String nameContains,
            String usernameContains,
            UserStatus status,
            int page,
            int size
    ) {
        public static Filter empty() {
            return new Filter(null, null, null, null, 0, 20);
        }
    }

    /**
     * Placeholder — impl will provide real Specification<UserEntity>.
     * This method validates filter invariants without DB access.
     */
    public boolean isEmpty(Filter filter) {
        if (filter == null) {
            return true;
        }
        return filter.emailContains() == null
                && filter.nameContains() == null
                && filter.usernameContains() == null
                && filter.status() == null;
    }

    /**
     * Debug-only: human-readable predicate description for logging/diagnostics.
     * Never use to build JPQL/SQL — impl provides real Specification/UserEntity.
     */
    public List<String> describePredicates(Filter filter) {
        List<String> predicates = new ArrayList<>();
        if (filter == null) {
            return predicates;
        }
        if (filter.emailContains() != null) {
            predicates.add("lower(email) LIKE %" + filter.emailContains().toLowerCase() + "%");
        }
        if (filter.nameContains() != null) {
            predicates.add("name ILIKE %" + filter.nameContains() + "%");
        }
        if (filter.usernameContains() != null) {
            predicates.add("lower(username) LIKE %" + filter.usernameContains().toLowerCase() + "%");
        }
        if (filter.status() != null) {
            predicates.add("status = " + filter.status());
        }
        return predicates;
    }
}
