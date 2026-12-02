package com.example.warehouse.web.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Форма выгрузки (POST /shipments). Строки привязываются по индексам:
 * lines[0].variantId, lines[0].locationId, lines[0].qty и т. д.
 *
 * Клиент присылает только идентификаторы и количество: остатки, правила ячейки
 * и существование вариантов сервер проверяет сам (StockService.shipStock).
 *
 * Идентификаторы намеренно String: битый клиент (например, «undefined» после сбоя JS)
 * не должен ронять привязку параметров в белую страницу 400 — контроллер парсит их сам
 * и возвращает понятное сообщение на странице выгрузки с сохранёнными данными.
 */
public class ShipmentForm {

    /** Магазин из справочника (необязательно): id, выбранный в списке «Кому». */
    private String storeId;
    private String requestKey;
    private String recipient;
    private String comment;
    private List<Line> lines = new ArrayList<>();

    public static class Line {
        private String variantId;
        private String locationId;
        /** Штрихкод — для восстановления строки на странице после ошибки формы. */
        private String barcode;
        private int qty;

        public String getVariantId() { return variantId; }
        public void setVariantId(String variantId) { this.variantId = variantId; }
        public String getLocationId() { return locationId; }
        public void setLocationId(String locationId) { this.locationId = locationId; }
        public String getBarcode() { return barcode; }
        public void setBarcode(String barcode) { this.barcode = barcode; }
        public int getQty() { return qty; }
        public void setQty(int qty) { this.qty = qty; }
    }

    public String getStoreId() { return storeId; }
    public void setStoreId(String storeId) { this.storeId = storeId; }
    public String getRequestKey() { return requestKey; }
    public void setRequestKey(String requestKey) { this.requestKey = requestKey; }
    public String getRecipient() { return recipient; }
    public void setRecipient(String recipient) { this.recipient = recipient; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public List<Line> getLines() { return lines; }
    public void setLines(List<Line> lines) { this.lines = lines; }
}
