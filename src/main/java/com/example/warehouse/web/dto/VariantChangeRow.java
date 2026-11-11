package com.example.warehouse.web.dto;

import java.time.Instant;

/**
 * Строка истории изменений варианта для страницы.
 *
 * DTO, а не сущность: шаблон не должен обращаться к ленивым связям
 * (variant.user), иначе будет LazyInitializationException и N+1.
 * Имя и название поля уже развёрнуты здесь, в сервисном слое транзакции.
 */
public record VariantChangeRow(
        Long id,
        Instant createdAt,
        String userName,
        String fieldLabel,
        String oldValue,
        String newValue,
        String reason
) {
}
