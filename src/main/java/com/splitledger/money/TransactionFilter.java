package com.splitledger.money;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.Predicate;

/**
 * Which of a user's transactions to list. Every field except {@code userId} is optional;
 * {@code from} is inclusive and {@code to} exclusive. {@code search} matches the note, ignoring case.
 */
public record TransactionFilter(UUID userId, TransactionType type, TransactionCategory category, Instant from,
                                Instant to, String search) {

    /** The filter, optionally limited to entries older than {@code cursor} in (occurredAt, id) order. */
    Specification<PersonalTransaction> toSpecification(PersonalTransaction cursor) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("user").get("id"), userId));
            if (type != null) where.add(cb.equal(root.get("type"), type));
            if (category != null) where.add(cb.equal(root.get("category"), category));
            if (from != null) where.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            if (to != null) where.add(cb.lessThan(root.get("occurredAt"), to));
            if (search != null && !search.isBlank()) {
                String pattern = "%" + escapeLike(search.trim().toLowerCase(Locale.ROOT)) + "%";
                where.add(cb.like(cb.lower(root.get("note")), pattern, '\\'));
            }
            if (cursor != null) {
                where.add(cb.or(
                        cb.lessThan(root.get("occurredAt"), cursor.getOccurredAt()),
                        cb.and(cb.equal(root.get("occurredAt"), cursor.getOccurredAt()),
                                cb.lessThan(root.<UUID>get("id"), cursor.getId()))));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /** So that a search for "50%" or "a_b" matches those characters literally. */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
