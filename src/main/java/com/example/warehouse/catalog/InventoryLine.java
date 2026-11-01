package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "inventory_lines", uniqueConstraints = @UniqueConstraint(columnNames = {"inventory_id", "location_id", "variant_id"}))
@Getter @Setter @NoArgsConstructor
public class InventoryLine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "inventory_id", nullable = false)
    private Inventory inventory;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "location_id", nullable = false)
    private Location location;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "variant_id", nullable = false)
    private Variant variant;
    @Column(name = "expected_qty", nullable = false)
    private int expectedQty;
    @Column(name = "counted_qty", nullable = false)
    private int countedQty;
    @Column(nullable = false)
    private int diff;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "reason_id")
    private InventoryReason reason;
    @Column(columnDefinition = "TEXT")
    private String comment;
}
