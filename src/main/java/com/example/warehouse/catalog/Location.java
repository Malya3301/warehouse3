package com.example.warehouse.catalog;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.ArrayList;

@Entity
@Table(name = "locations")
@Getter @Setter @NoArgsConstructor
public class Location {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "warehouse_id", nullable = false)
    private Warehouse warehouse;

    @Column(name = "rack_code", length = 10)
    private String rackCode;

    @Column(name = "shelf_number")
    private Integer shelfNumber;

    @Column(name = "cell_number")
    private Integer cellNumber;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 20)
    private String type;

    private String name;

    @Column(nullable = false, unique = true, length = 20)
    private String barcode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_user_id")
    private AppUser responsibleUser;

    @Column(name = "is_archived", nullable = false)
    private boolean archived = false;

    @JsonIgnore
    public boolean isShowcase() {
        return "SHOWCASE".equals(type) || (warehouse != null && "SHOWCASE".equals(warehouse.getType()));
    }

    // Связь с остатками в этой ячейке
    // ДОБАВЬ @JsonIgnore ЗДЕСЬ:
    @OneToMany(mappedBy = "location", fetch = FetchType.LAZY)
    @JsonIgnore
    private List<Stock> stocks = new ArrayList<>();

    public int getTotalQty() {
        if (stocks == null || stocks.isEmpty()) {
            return 0;
        }
        return stocks.stream().mapToInt(Stock::getQty).sum();
    }

    public String generateCode() {
        if (type.equals("SUITCASE")) {
            return "C-" + String.format("%03d", id != null ? id : 0);
        } else if (rackCode != null) {
            return rackCode + "-" + shelfNumber + "-" + cellNumber;
        } else {
            return "V-" + shelfNumber + "-" + cellNumber;
        }
    }
}
