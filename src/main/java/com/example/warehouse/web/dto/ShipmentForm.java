package com.example.warehouse.web.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Форма выгрузки (POST /shipments). Строки привязываются по индексам:
 * lines[0].variantId, lines[0].locationId, lines[0].qty и т. д.
 *
 * Клиент присылает только идентификаторы и количество: остатки, правила ячейки
 * и существование вариантов сервер проверяет сам (StockService.shipStock).
 */
public class ShipmentForm {

    private String recipient;
    private String comment;
    private List<Line> lines = new ArrayList<>();

    public static class Line {
        private Long variantId;
        private Long locationId;
        private int qty;

        public Long getVariantId() { return variantId; }
        public void setVariantId(Long variantId) { this.variantId = variantId; }
        public Long getLocationId() { return locationId; }
        public void setLocationId(Long locationId) { this.locationId = locationId; }
        public int getQty() { return qty; }
        public void setQty(int qty) { this.qty = qty; }
    }

    public String getRecipient() { return recipient; }
    public void setRecipient(String recipient) { this.recipient = recipient; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public List<Line> getLines() { return lines; }
    public void setLines(List<Line> lines) { this.lines = lines; }
}
