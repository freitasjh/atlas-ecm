package br.com.fusionlf.ecm.company.impl.specification;

import br.com.fusionlf.ecm.company.api.domain.CompanyFilter;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class CompanySpecification {

    /**
     * Slug of the internal platform company (seeded, settings.platform_owned=true).
     * Never a tenant; excluded from listings unless explicitly opted in.
     */
    public static final String INTERNAL_PLATFORM_SLUG = "atlas-platform";

    private CompanySpecification() {
    }

    public static Specification<CompanyEntity> createFilter(CompanyFilter filter) {
        return createFilter(filter, null);
    }

    public static Specification<CompanyEntity> createFilter(CompanyFilter filter, CompanyContext ctx) {
        return (root, query, cb) -> {
            if (query.getOrderList().isEmpty() && !Long.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(root.get("createdAt")));
            }

            if (filter == null) {
                return cb.notEqual(root.get("slug"), INTERNAL_PLATFORM_SLUG);
            }

            List<Predicate> predicates = new ArrayList<>();

            if (!filter.isIncludeInternal()) {
                predicates.add(cb.notEqual(root.get("slug"), INTERNAL_PLATFORM_SLUG));
            }

            if (filter.getName() != null && !filter.getName().isBlank()) {
                String escaped = escapeLike(filter.getName().trim().toLowerCase());
                String pattern = "%" + escaped + "%";
                Predicate legalName = cb.like(cb.lower(root.get("legalName")), pattern, '\\');
                Predicate tradeName = cb.like(cb.lower(root.get("tradeName")), pattern, '\\');
                predicates.add(cb.or(legalName, tradeName));
            }

            if (filter.getSlug() != null && !filter.getSlug().isBlank()) {
                predicates.add(cb.equal(root.get("slug"), filter.getSlug().trim()));
            }

            if (filter.getDocument() != null && !filter.getDocument().isBlank()) {
                String doc = filter.getDocument().replaceAll("[^0-9A-Za-z]", "").toUpperCase();
                predicates.add(cb.equal(root.get("document"), doc));
            }

            if (filter.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), filter.getStatus()));
            }

            if (filter.getType() != null) {
                predicates.add(cb.equal(root.get("type"), filter.getType()));
            }

            if (filter.getCity() != null && !filter.getCity().isBlank()) {
                String escaped = escapeLike(filter.getCity().trim().toLowerCase());
                String cityPattern = "%" + escaped + "%";
                Predicate cityPredicate = cb.like(
                        cb.lower(cb.function("jsonb_extract_path_text", String.class,
                                root.get("addressJson"), cb.literal("city"))),
                        cityPattern, '\\');
                predicates.add(cityPredicate);
            }

            if (filter.getState() != null && !filter.getState().isBlank()) {
                String escaped = escapeLike(filter.getState().trim().toLowerCase());
                String statePattern = "%" + escaped + "%";
                Predicate statePredicate = cb.like(
                        cb.lower(cb.function("jsonb_extract_path_text", String.class,
                                root.get("addressJson"), cb.literal("state"))),
                        statePattern, '\\');
                predicates.add(statePredicate);
            }

            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
