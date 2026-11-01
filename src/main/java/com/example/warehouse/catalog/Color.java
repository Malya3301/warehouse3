package com.example.warehouse.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "colors")
@Getter @Setter @NoArgsConstructor
public class Color {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private String code;
    @Column(nullable = false)
    private String name;
    @Column(nullable = false, length = 7)
    private String hex = "#808080";
    @Enumerated(EnumType.STRING)
    @Column(name = "color_group", nullable = false, length = 20)
    private ColorGroup colorGroup = ColorGroup.REGULAR;
    @Column(name = "sort_order")
    private Integer sortOrder;
    @Column(name = "short_name", length = 50)
    private String shortName;
    @Column(name = "is_archived", nullable = false)
    private boolean archived = false;
}
