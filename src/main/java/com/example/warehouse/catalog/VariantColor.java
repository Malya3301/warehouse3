package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "variant_colors", uniqueConstraints = @UniqueConstraint(
        name = "uq_variant_colors_pair", columnNames = {"variant_id", "color_id", "finish_id"}))
@Getter @Setter @NoArgsConstructor
public class VariantColor {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private Variant variant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "color_id", nullable = false)
    private Color color;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "finish_id", nullable = false)
    private ColorFinish finish;

    @Column(nullable = false)
    private int position;
}
