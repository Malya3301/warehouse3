package com.example.warehouse.web.dto;

import java.util.List;

/** Простая страница результатов: содержимое + метаданные пагинации. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {

    public long totalPages() {
        if (size <= 0) {
            return 1;
        }
        return Math.max(1, (totalElements + size - 1) / size);
    }

    public boolean hasPrev() {
        return page > 0;
    }

    public boolean hasNext() {
        return page + 1 < totalPages();
    }

    public long firstOnPage() {
        return totalElements == 0 ? 0 : (long) page * size + 1;
    }

    public long lastOnPage() {
        return Math.min(totalElements, (long) (page + 1) * size);
    }
}
