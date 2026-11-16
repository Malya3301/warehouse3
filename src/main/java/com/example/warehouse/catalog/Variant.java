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

    // Делаем опциональным (для аксессуаров null)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id")
    private FrameModel frameModel;

    // Legacy column retained during transition
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "color_id")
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

    // === НОВЫЕ ПОЛЯ ДЛЯ АКСЕССУАРОВ ===
    @Column(name = "is_accessory", nullable = false)
    private boolean accessory = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accessory_type_id")
    private AccessoryType accessoryType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accessory_material_id")
    private AccessoryMaterial accessoryMaterial;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand; // Прямая ссылка на бренд для аксессуаров

    @OneToMany(mappedBy = "variant", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC, id ASC")
    private java.util.List<VariantColor> variantColors = new java.util.ArrayList<>();

    public void addVariantColor(VariantColor value) {
        if (variantColors == null) variantColors = new java.util.ArrayList<>();
        value.setVariant(this);
        variantColors.add(value);
    }

    // Методы для получения меток (с учётом того, что это аксессуар)
    public String getColorsLabel() { return colorsLabel(false, false); }
    public String getColorsLabelShort() { return colorsLabel(true, false); }
    public String getColorsLabelForInterface() { return colorsLabel(false, true); }

    private String colorsLabel(boolean shortNames, boolean interfaceMode) {
        if (variantColors == null || variantColors.isEmpty()) {
            return color == null ? "" : color.getName();
        }
        return variantColors.stream()
                .sorted(java.util.Comparator.comparingInt(VariantColor::getPosition))
                .map(vc -> {
                    Color c = vc.getColor();
                    String name = shortNames && c.getShortName() != null && !c.getShortName().isBlank()
                            ? c.getShortName() : c.getName();
                    // Для аксессуаров не добавляем тип отделки (только цвета)
                    if (accessory) return name;
                    if (c.getColorGroup() == ColorGroup.TRANSPARENT || vc.getFinish().isDefaultFinish()) return name;
                    return name + " " + vc.getFinish().getName().toLowerCase(java.util.Locale.forLanguageTag("ru"));
                })
                .collect(java.util.stream.Collectors.joining(interfaceMode ? " + " : ", "));
    }

    /**
     * «Название» варианта для UI и логов:
     *  - для оправы: «Бренд · Код модели»
     *  - для аксессуара: «Бренд · Тип» (например, «RayBan · Платок»)
     */
    public String getDisplayName() {
        if (accessory) {
            String brandName = brand != null ? brand.getName() : "—";
            String typeName = accessoryType != null ? accessoryType.getName() : "Аксессуар";
            return brandName + " · " + typeName;
        }
        if (frameModel != null) {
            return frameModel.getBrand().getName() + " " + frameModel.getCode();
        }
        return "Неизвестный вариант";
    }

    @PrePersist
    private void ensureLegacyColorKey() {
        if ((colorsKey == null || colorsKey.isBlank()) && color != null && color.getId() != null) {
            colorsKey = color.getId() + ":1";
        }
    }

    @Transient
    private Integer totalStockQty;

    public Integer getTotalStockQty() {
        return totalStockQty != null ? totalStockQty : 0;
    }

    public void setTotalStockQty(Integer totalStockQty) {
        this.totalStockQty = totalStockQty;
    }

}