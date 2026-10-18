package com.example.warehouse.web.dto;

/**
 * Один элемент хлебных крошек.
 * url == null означает «текущая страница» (не ссылка).
 */
public record Breadcrumb(String url, String title) {

    /** Текущая (последняя) крошка — без ссылки. */
    public static Breadcrumb current(String title) {
        return new Breadcrumb(null, title);
    }

    public static Breadcrumb of(String url, String title) {
        return new Breadcrumb(url, title);
    }
}
