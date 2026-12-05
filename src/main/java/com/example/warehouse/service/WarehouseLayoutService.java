package com.example.warehouse.service;

import com.example.warehouse.catalog.Warehouse;
import com.example.warehouse.catalog.repository.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional
public class WarehouseLayoutService {
    private final JdbcTemplate db;
    private final WarehouseRepository warehouses;

    public void saveWarehouse(Long id, String name, String type) {
        String label = name.strip();
        if (label.isEmpty() || label.length() > 100)
            throw new IllegalArgumentException("Укажите название склада длиной до 100 символов.");
        // Сериализует проверку названий даже при одновременном создании двух складов.
        db.execute("LOCK TABLE warehouses IN SHARE ROW EXCLUSIVE MODE");
        if (db.queryForObject("SELECT count(*) FROM warehouses WHERE NOT is_archived AND lower(name)=lower(?) AND id<>?",
                Integer.class, label, id == null ? -1L : id) > 0)
            throw new IllegalArgumentException("Склад с таким названием уже есть.");
        Warehouse warehouse = id == null ? new Warehouse() : activeWarehouse(id);
        if (id == null) {
            if (!"WAREHOUSE".equals(type) && !"SHOWCASE".equals(type))
                throw new IllegalArgumentException("Выберите склад или витрину.");
            warehouse.setType(type);
        }
        warehouse.setName(label);
        warehouses.save(warehouse);
    }

    private Warehouse activeWarehouse(long id) {
        db.queryForList("SELECT id FROM warehouses WHERE id=? FOR UPDATE", Long.class, id);
        return warehouses.findById(id).filter(w -> !w.isArchived())
                .orElseThrow(() -> new IllegalArgumentException("Склад не найден или уже в архиве."));
    }

    public void addSamplePlace(long id, String name) {
        Warehouse warehouse = activeWarehouse(id);
        String label = name.strip();
        if (label.isEmpty() || label.length() > 100)
            throw new IllegalArgumentException("Введите название длиной до 100 символов.");
        boolean showcase = "SHOWCASE".equals(warehouse.getType());
        String barcode = db.queryForObject(showcase ? "SELECT nextval('seq_barcode_location')::text"
                : "SELECT nextval('seq_barcode_suitcase_layout')::text", String.class);
        db.update("""
                INSERT INTO locations (warehouse_id, type, name, barcode, code)
                VALUES (?, ?, ?, ?, ?)
                """, id, showcase ? "SHOWCASE" : "SUITCASE", label, barcode, (showcase ? "В-" : "Ч-") + barcode);
    }

    public void archiveWarehouse(long id) {
        Warehouse warehouse = activeWarehouse(id);
        lockLocations(id);
        ensureEmpty(id, null, 0, 0);
        db.update("UPDATE locations SET is_archived=true WHERE warehouse_id=?", id);
        warehouse.setArchived(true);
    }

    private void lockLocations(long id) {
        db.queryForList("SELECT id FROM locations WHERE warehouse_id=? ORDER BY id FOR UPDATE", Long.class, id);
    }

    private void ensureEmpty(long id, String rack, int shelves, int cells) {
        String query = """
                SELECT l.code FROM locations l JOIN stock s ON s.location_id=l.id
                WHERE l.warehouse_id=? AND s.qty>0
                """;
        var occupied = rack == null ? db.queryForList(query + " LIMIT 1", String.class, id)
                : db.queryForList(query + " AND l.rack_code=? AND (l.shelf_number>? OR l.cell_number>?) LIMIT 1",
                        String.class, id, rack, shelves, cells);
        if (!occupied.isEmpty())
            throw new IllegalArgumentException("Сначала переместите остаток из " + occupied.get(0) + ".");
    }

    private void requireRack(long id, String rack) {
        if (db.queryForObject("SELECT count(*) FROM locations WHERE warehouse_id=? AND rack_code=? AND NOT is_archived",
                Integer.class, id, rack) == 0) throw new IllegalArgumentException("Стеллаж не найден.");
    }

    public void archiveRack(long id, String rack) {
        activeWarehouse(id);
        lockLocations(id);
        requireRack(id, rack);
        ensureEmpty(id, rack, 0, 0);
        db.update("UPDATE locations SET is_archived=true WHERE warehouse_id=? AND rack_code=?", id, rack);
    }

    public void saveRack(long id, String original, String requested, int shelves, int cells) {
        String rack = requested.strip().toUpperCase(Locale.ROOT);
        if (!rack.matches("[\\p{L}0-9]{1,2}")) throw new IllegalArgumentException("Введите одну или две буквы или цифры для кода стеллажа.");
        if (shelves < 1 || shelves > 10 || cells < 1 || cells > 50)
            throw new IllegalArgumentException("Укажите от 1 до 10 полок и от 1 до 50 ячеек на полке.");
        activeWarehouse(id);
        lockLocations(id);
        if (!rack.equals(original) && db.queryForObject("SELECT count(*) FROM locations WHERE upper(rack_code)=?", Integer.class, rack) > 0)
            throw new IllegalArgumentException("Код стеллажа уже используется или сохранён в архиве.");
        if (original != null) {
            requireRack(id, original);
            ensureEmpty(id, original, shelves, cells);
            db.update("""
                    UPDATE locations SET rack_code=?, code=concat(?, '-', shelf_number, '-', cell_number),
                        is_archived=((is_archived AND NOT archived_by_resize) OR shelf_number>? OR cell_number>?),
                        archived_by_resize=((NOT is_archived OR archived_by_resize) AND (shelf_number>? OR cell_number>?))
                    WHERE warehouse_id=? AND rack_code=? AND cell_number>0
                    """, rack, rack, shelves, cells, shelves, cells, id, original);
        }
        db.update("""
                INSERT INTO locations (warehouse_id,rack_code,shelf_number,cell_number,code,type,barcode)
                SELECT ?, ?, s, c, concat(?, '-', s, '-', c), 'SHELF', nextval('seq_barcode_location')::text
                FROM generate_series(1,?) s CROSS JOIN generate_series(1,?) c
                WHERE NOT EXISTS (SELECT 1 FROM locations l WHERE l.warehouse_id=? AND l.rack_code=?
                                    AND l.shelf_number=s AND l.cell_number=c)
                """, id, rack, rack, shelves, cells, id, rack);
    }
}
