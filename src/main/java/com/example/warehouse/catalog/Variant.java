package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "variants")
@Getter @Setter @NoArgsConstructor
public class Variant {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id", nullable = false)
    private FrameModel frameModel;

    /** Legacy column retained during transition and for existing integrations. */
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

    @Column(name = "colors_key", nullable = false, length = 1000)
    private String colorsKey;

    @OneToMany(mappedBy = "variant", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC, id ASC")
    private java.util.List<VariantColor> variantColors = new java.util.ArrayList<>();

    public void addVariantColor(VariantColor value) {
        if (variantColors == null) variantColors = new java.util.ArrayList<>();
        value.setVariant(this);
        variantColors.add(value);
    }

    public String getColorsLabel() { return colorsLabel(false, false); }
    public String getColorsLabelShort() { return colorsLabel(true, false); }
    public String getColorsLabelForInterface() { return colorsLabel(false, true); }

    private String colorsLabel(boolean shortNames, boolean interfaceMode) {
        if (variantColors == null || variantColors.isEmpty()) return color == null ? "" : color.getName();
        return variantColors.stream().sorted(java.util.Comparator.comparingInt(VariantColor::getPosition))
                .map(vc -> {
                    Color c = vc.getColor();
                    String name = shortNames && c.getShortName() != null && !c.getShortName().isBlank()
                            ? c.getShortName() : c.getName();
                    if (c.getColorGroup() == ColorGroup.TRANSPARENT || vc.getFinish().isDefaultFinish()) return name;
                    return name + " " + vc.getFinish().getName().toLowerCase(java.util.Locale.forLanguageTag("ru"));
                }).collect(java.util.stream.Collectors.joining(interfaceMode ? " + " : ", "));
    }

    @PrePersist
    private void ensureLegacyColorKey() {
        // Compatibility for existing callers which still construct a one-color Variant directly.
        if ((colorsKey == null || colorsKey.isBlank()) && color != null && color.getId() != null) {
            colorsKey = color.getId() + ":1";
        }
    }
}
