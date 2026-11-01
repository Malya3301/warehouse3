package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "inventory_cells", uniqueConstraints = @UniqueConstraint(columnNames = {"inventory_id", "location_id"}))
@Getter @Setter @NoArgsConstructor
public class InventoryCell {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "inventory_id", nullable = false)
    private Inventory inventory;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "location_id", nullable = false)
    private Location location;
    @Column(nullable = false)
    private boolean counted;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "counted_by")
    private AppUser countedBy;
    @Column(name = "counted_at")
    private Instant countedAt;
    @Column(name = "count_started_at")
    private Instant countStartedAt;
    @Column(name = "had_movements_during_count", nullable = false)
    private boolean hadMovementsDuringCount;
    @Column(nullable = false)
    private boolean excluded;
    @Column(name = "exclusion_comment", columnDefinition = "TEXT")
    private String exclusionComment;
}
