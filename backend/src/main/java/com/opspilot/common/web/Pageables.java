package com.opspilot.common.web;

import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import com.opspilot.common.exception.InvalidRequestException;

/**
 * Guards list endpoints against client-controlled sorting and page sizes.
 *
 * Without a whitelist, "?sort=passwordHash" or "?sort=doesNotExist" would reach the database layer:
 * the first leaks information through ordering, the second becomes a 500 error.
 */
public final class Pageables {

    public static final int MAX_PAGE_SIZE = 100;

    private Pageables() {
    }

    public static Pageable restrict(Pageable requested, Set<String> sortableProperties, Sort defaultSort) {
        for (Sort.Order order : requested.getSort()) {
            if (!sortableProperties.contains(order.getProperty())) {
                throw new InvalidRequestException("Cannot sort by '" + order.getProperty()
                        + "'. Allowed: " + String.join(", ", sortableProperties.stream().sorted().toList()));
            }
        }
        Sort sort = requested.getSort().isSorted() ? requested.getSort() : defaultSort;
        int size = Math.min(requested.getPageSize(), MAX_PAGE_SIZE);
        return PageRequest.of(requested.getPageNumber(), size, sort);
    }
}
