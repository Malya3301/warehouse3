package com.example.warehouse.catalog;

import com.example.warehouse.catalog.AppUser;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "operations")
@Getter @Setter @NoArgsConstructor
public class Operation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String type; // RECEIPT, SHIPMENT, MOVE, ADJUSTMENT, STORE_SAMPLE, REVERSE; INVENTORY может быть только в старых данных

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id")
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_from_id")
    private Location locationFrom;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_to_id")
    private Location locationTo;

    @Column(columnDefinition = "TEXT")
    private String comment;

    /** «Кому»: название магазина или получатель свободным текстом (миграция V8). */
    @Column(length = 255)
    private String recipient;

    private String reason;

    @Column(name = "shipment_request_key", updatable = false)
    private UUID shipmentRequestKey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reverses_id")
    private Operation reverses;
}
