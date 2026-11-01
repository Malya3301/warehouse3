package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "inventory_scans")
@Getter @Setter @NoArgsConstructor
public class InventoryScan {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "inventory_id", nullable = false)
    private Inventory inventory;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "location_id", nullable = false)
    private Location location;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "variant_id", nullable = false)
    private Variant variant;
    @Column(nullable = false)
    private int delta;
    @Column(nullable = false)
    private boolean manual;
    @Column(name = "previous_qty")
    private Integer previousQty;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(nullable = false)
    private boolean cancelled;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "reverses_scan_id")
    private InventoryScan reversesScan;
}
