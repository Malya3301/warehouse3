package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "variants", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"model_id", "color_id", "size_lens", "size_bridge", "size_temple"})
})
@Getter @Setter @NoArgsConstructor
public class Variant {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id", nullable = false)
    private FrameModel frameModel; // <-- Было Model model, стало FrameModel frameModel

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "color_id", nullable = false)
    private Color color;

    @Column(nullable = false)
    private int sizeLens;
    @Column(nullable = false)
    private int sizeBridge;
    @Column(nullable = false)
    private int sizeTemple;

    @Column(nullable = false, unique = true)
    private String barcode;

    @Column(name = "is_archived", nullable = false)
    private boolean archived = false;

}