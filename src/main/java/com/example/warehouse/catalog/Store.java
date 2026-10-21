package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Магазин (справочник). Архивация вместо удаления: archived = true.
 * Название уникально среди активных, без учёта регистра (частичный индекс в БД, V9).
 */
@Entity
@Table(name = "stores")
@Getter @Setter @NoArgsConstructor
public class Store {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String address;

    /** Контактное лицо/телефон свободным текстом (историческое поле из V3). */
    private String contactInfo;

    /** Телефон магазина (V9). */
    private String phone;

    /** Заметка (V9). */
    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "is_archived", nullable = false)
    private boolean archived = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
