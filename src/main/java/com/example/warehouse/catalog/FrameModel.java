package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "frame_models", uniqueConstraints = @UniqueConstraint(columnNames = {"brand_id", "code"}))
@Getter @Setter @NoArgsConstructor
public class FrameModel {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id", nullable = false)
    private Brand brand;

    @Column(nullable = false)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gender_id")
    private Gender gender;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "material_id")
    private Material material;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shape_id")
    private Shape shape;

    private String photoPath;

    @Column(name = "is_sunglasses", nullable = false)
    private boolean sunglasses = false;

    @Column(precision = 12, scale = 2)
    private BigDecimal cost;

    @Column(name = "is_archived", nullable = false)
    private boolean archived = false;
}
