package com.opspilot.common.web;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/**
 * The ONE shape every list endpoint returns (docs/API_DOCUMENTATION.md, "Pagination"):
 * <pre>{ "content": [...], "page": { "number": 0, "size": 20, "totalElements": 57, "totalPages": 3 } }</pre>
 *
 * Why not return Spring's Page directly? Its JSON contains internal fields (pageable, sort objects, ...)
 * that can change between Spring versions; our API contract must not change because a library did.
 */
public record PageResponse<T>(List<T> content, PageMetadata page) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(
                page.getContent().stream().map(mapper).toList(),
                new PageMetadata(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()));
    }

    public record PageMetadata(int number, int size, long totalElements, int totalPages) {
    }
}
