package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "warehouses")
@Getter @Setter @NoArgsConstructor
public class Warehouse {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String name;
    @Column(name = "is_archived", nullable = false)
    private boolean archived;
    @Column(nullable = false, length = 20)
    private String type; // WAREHOUSE, SHOWCASE
}