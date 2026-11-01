package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "inventories")
@Getter @Setter @NoArgsConstructor
public class Inventory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long number;

    @Column(name = "area_type", nullable = false, length = 20)
    private String areaType;

    @Column(name = "area_id", nullable = false)
    private Long areaId;

    @Column(name = "area_rack_code", length = 10)
    private String areaRackCode;

    @Column(name = "area_shelf_number")
    private Integer areaShelfNumber;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(nullable = false)
    private boolean blind = true;

    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "created_by", nullable = false)
    private AppUser createdBy;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "started_by")
    private AppUser startedBy;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "approved_by")
    private AppUser approvedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "started_at")
    private Instant startedAt;
    @Column(name = "review_at")
    private Instant reviewAt;
    @Column(name = "posted_at")
    private Instant postedAt;
    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(columnDefinition = "TEXT")
    private String comment;
}
