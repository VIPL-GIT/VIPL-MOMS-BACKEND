package com.tattvamedha.moms.common.persistence;

import com.tattvamedha.moms.common.api.PageResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.function.Function;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Paging for tables that grow to lakhs or millions of rows (appointments, charges, notifications...).
 *
 * <p>The page is read as a slice (size + 1 rows, so "is there a next page" is known for free). If there is no next
 * page the total is exact without any count query. Otherwise rows are counted only up to
 * {@link PageResponse#COUNT_CAP} + 1, and a larger total is reported as "10,000+" ({@code totalCapped}).
 * Measured on 7.6 lakh appointments: see docs/PERFORMANCE.md.
 */
public final class CappedPaging {

    private CappedPaging() {
    }

    public static <E, R> PageResponse<R> page(JpaSpecificationExecutor<E> repository, EntityManager em, Class<E> type,
                                              Specification<E> spec, Pageable pageable, Function<E, R> mapper) {
        Slice<E> slice = repository.findBy(spec, q -> q.sortBy(pageable.getSort()).slice(pageable));
        var content = slice.getContent().stream().map(mapper).toList();
        long before = (long) pageable.getPageNumber() * pageable.getPageSize();
        if (!slice.hasNext()) {
            long total = before + content.size();
            if (content.isEmpty() && pageable.getPageNumber() > 0) {
                total = countUpTo(em, type, spec, PageResponse.COUNT_CAP + 1);
                return PageResponse.capped(content, pageable.getPageNumber(), pageable.getPageSize(), total);
            }
            return PageResponse.capped(content, pageable.getPageNumber(), pageable.getPageSize(), total);
        }
        long counted = Math.max(before + content.size() + 1, countUpTo(em, type, spec, PageResponse.COUNT_CAP + 1));
        return PageResponse.capped(content, pageable.getPageNumber(), pageable.getPageSize(), counted);
    }

    /** Number of matching rows, stopping at {@code limit} (reads at most {@code limit} IDs). */
    static <E> long countUpTo(EntityManager em, Class<E> type, Specification<E> spec, long limit) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Object> q = cb.createQuery(Object.class);
        Root<E> root = q.from(type);
        Predicate where = spec == null ? null : spec.toPredicate(root, q, cb);
        q.select(root.get("id"));
        if (where != null) {
            q.where(where);
        }
        return em.createQuery(q).setMaxResults((int) Math.min(Integer.MAX_VALUE, limit)).getResultList().size();
    }
}
