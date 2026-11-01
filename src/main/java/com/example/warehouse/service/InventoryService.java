package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InventoryService {
    public static final String DRAFT = "DRAFT", COUNTING = "COUNTING", REVIEW = "REVIEW", POSTED = "POSTED", CANCELLED = "CANCELLED";

    private final InventoryRepository inventoryRepository;
    private final InventoryCellRepository cellRepository;
    private final InventoryLineRepository lineRepository;
    private final InventoryScanRepository scanRepository;
    private final InventoryReasonRepository reasonRepository;
    private final LocationRepository locationRepository;
    private final WarehouseRepository warehouseRepository;
    private final StockRepository stockRepository;
    private final VariantRepository variantRepository;
    private final AppUserRepository userRepository;
    private final StockService stockService;

    @Transactional(readOnly = true)
    public List<Inventory> list() { return inventoryRepository.findAllByOrderByCreatedAtDesc(); }

    @Transactional(readOnly = true)
    public Inventory get(Long id) {
        return inventoryRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Инвентаризация не найдена"));
    }

    @Transactional(readOnly = true)
    public List<Location> areaCells(String type, Long id, String rack, Integer shelf) {
        return resolveCells(type, id, rack, shelf);
    }

    @Transactional
    public Inventory create(String type, Long areaId, String rack, Integer shelf, boolean blind, String comment, String username) {
        AppUser creator = user(username);
        List<Location> cells = resolveCells(type, areaId, rack, shelf);
        if (cells.isEmpty()) throw new IllegalArgumentException("В выбранной области нет ячеек склада для подсчёта");
        locationRepository.lockByIds(cells.stream().map(Location::getId).sorted().toList());
        Set<Long> requested = cells.stream().map(Location::getId).collect(Collectors.toSet());
        for (Inventory open : inventoryRepository.findAllByOrderByCreatedAtDesc()) {
            if (Set.of(DRAFT, COUNTING, REVIEW).contains(open.getStatus()) &&
                    cellsInArea(open).stream().anyMatch(c -> requested.contains(c.getId()))) {
                throw new IllegalStateException("Область пересекается с незавершённой инвентаризацией №" + open.getNumber());
            }
        }
        Inventory inventory = new Inventory();
        inventory.setNumber(inventoryRepository.nextNumber());
        inventory.setAreaType(type); inventory.setAreaId(areaId); inventory.setAreaRackCode(rack);
        inventory.setAreaShelfNumber(shelf); inventory.setStatus(DRAFT); inventory.setBlind(blind);
        inventory.setCreatedBy(creator); inventory.setCreatedAt(Instant.now()); inventory.setComment(clean(comment));
        inventory = inventoryRepository.save(inventory);
        for (Location location : cells) {
            InventoryCell cell = new InventoryCell(); cell.setInventory(inventory); cell.setLocation(location);
            cellRepository.save(cell);
        }
        return inventory;
    }

    @Transactional
    public Inventory start(Long id, String username) {
        Inventory inv = get(id); requireStatus(inv, DRAFT);
        List<InventoryCell> cells = cellRepository.findByInventoryIdOrderByLocationCode(id);
        List<Long> locationIds = cells.stream().map(c -> c.getLocation().getId()).toList();
        locationRepository.lockByIds(locationIds.stream().sorted().toList());
        cells = cellRepository.lockByInventoryId(id);
        List<Stock> stocks = locationIds.isEmpty() ? List.of() : stockRepository.findPositiveForLocations(locationIds);
        Map<String, InventoryLine> lines = new LinkedHashMap<>();
        for (Stock stock : stocks) {
            InventoryLine line = new InventoryLine(); line.setInventory(inv); line.setLocation(stock.getLocation());
            line.setVariant(stock.getVariant()); line.setExpectedQty(stock.getQty()); line.setCountedQty(0);
            line.setDiff(-stock.getQty()); lines.put(pair(stock.getLocation().getId(), stock.getVariant().getId()), line);
        }
        lineRepository.saveAll(lines.values());
        inv.setStartedBy(user(username)); inv.setStartedAt(Instant.now()); inv.setStatus(COUNTING);
        return inv;
    }

    private List<Location> resolveCells(String type, Long id, String rack, Integer shelf) {
        if (type == null || id == null) throw new IllegalArgumentException("Выберите область инвентаризации");
        return switch (type) {
            case "CELL" -> locationRepository.findById(id).filter(l -> isShelf(l) && !l.isArchived()).map(List::of).orElse(List.of());
            case "SHELF" -> {
                if (rack == null || rack.isBlank() || shelf == null) throw new IllegalArgumentException("Укажите стеллаж и номер полки");
                yield locationRepository.findByWarehouseAndRackAndShelf(id, rack, shelf).stream().filter(this::isShelf).toList();
            }
            case "RACK" -> locationRepository.findByWarehouseIdAndTypeAndArchivedFalseOrderByCode(id, "SHELF").stream()
                    .filter(l -> Objects.equals(rack, l.getRackCode())).toList();
            case "WAREHOUSE" -> locationRepository.findByWarehouseIdAndTypeAndArchivedFalseOrderByCode(id, "SHELF");
            default -> throw new IllegalArgumentException("Неизвестный тип области инвентаризации");
        };
    }

    private List<Location> cellsInArea(Inventory inv) {
        List<InventoryCell> snapshot = cellRepository.findByInventoryIdOrderByLocationCode(inv.getId());
        if (!snapshot.isEmpty()) return snapshot.stream().map(InventoryCell::getLocation).toList();
        return resolveCells(inv.getAreaType(), inv.getAreaId(), inv.getAreaRackCode(), inv.getAreaShelfNumber());
    }

    private boolean isShelf(Location location) {
        return "SHELF".equals(location.getType()) && location.getWarehouse() != null
                && "WAREHOUSE".equals(location.getWarehouse().getType());
    }
    private String pair(Long locationId, Long variantId) { return locationId + ":" + variantId; }
    private String clean(String text) { return text == null || text.isBlank() ? null : text.trim(); }

    private AppUser user(String username) {
        return userRepository.findByUsername(username).orElseThrow(() -> new IllegalArgumentException("Пользователь не найден"));
    }
    private void requireManager(AppUser user) {
        if (!"ADMIN".equals(user.getRole()) && !"MANAGER".equals(user.getRole()))
            throw new IllegalStateException("Недостаточно прав для этого действия");
    }
    private void requireStatus(Inventory inventory, String status) {
        if (!status.equals(inventory.getStatus())) throw new IllegalStateException("Действие недоступно для инвентаризации в статусе " + inventory.getStatus());
    }
    private Inventory activeCounting(Long id) { Inventory inv = get(id); requireStatus(inv, COUNTING); return inv; }
    private InventoryCell requireCell(Inventory inv, Long locationId) {
        return cellRepository.findByInventoryIdAndLocationId(inv.getId(), locationId)
                .orElseThrow(() -> new IllegalArgumentException("Ячейка не входит в инвентаризацию №" + inv.getNumber()));
    }

    @Transactional
    public CountResult scan(Long id, Long locationId, String code, String username) {
        Inventory inv = activeCounting(id);
        InventoryCell cell = requireCell(inv, locationId);
        String barcode = code == null ? "" : code.trim();
        Location scannedCell = locationRepository.findByBarcode(barcode).orElse(null);
        if (scannedCell != null) {
            if (!scannedCell.getId().equals(locationId))
                throw new IllegalArgumentException("Отсканирована другая ячейка. Выберите её отдельно.");
            return new CountResult("CELL", scannedCell.getCode(), 0, null, null);
        }
        Variant variant = variantRepository.findByBarcode(barcode).orElse(null);
        if (variant == null) return new CountResult("UNKNOWN", "Штрихкод не найден. Проверьте этикетку.", 0, null, null);
        InventoryLine line = lineRepository.findByInventoryIdAndLocationIdAndVariantId(id, locationId, variant.getId())
                .orElseGet(() -> newLine(inv, cell.getLocation(), variant, 0));
        int next = line.getCountedQty() + 1;
        if (next > 500) return new CountResult("WARNING", "Подозрительно большое количество: больше 500.", line.getCountedQty(), variant, line.getExpectedQty());
        line.setCountedQty(next);
        line.setDiff(next - line.getExpectedQty());
        saveScan(inv, cell.getLocation(), variant, 1, false, null, username, null);
        resetCounted(cell);
        boolean otherModel = line.getExpectedQty() == 0 && (hasDifferentModel(cell.getLocation(), variant.getFrameModel().getId())
                || lineRepository.findByInventoryId(id).stream().anyMatch(existing -> existing.getLocation().getId().equals(locationId)
                && existing.getExpectedQty() > 0 && !existing.getVariant().getFrameModel().getId().equals(variant.getFrameModel().getId())));
        boolean suspicious = line.getExpectedQty() > 0 && next > line.getExpectedQty() * 3;
        String warning = otherModel ? "Внимание: оправа относится к другой модели, чем содержимое ячейки."
                : suspicious ? "Подозрительно большое количество: больше трёх ожидаемого." : null;
        return new CountResult(warning == null ? "VARIANT" : "WARNING", warning, next, variant, line.getExpectedQty());
    }

    @Transactional
    public CountResult manual(Long id, Long locationId, Long variantId, int quantity, String username) {
        if (quantity < 0 || quantity > 500) throw new IllegalArgumentException("Количество должно быть от 0 до 500");
        Inventory inv = activeCounting(id);
        InventoryCell cell = requireCell(inv, locationId);
        Variant variant = variantRepository.findById(variantId).orElseThrow(() -> new IllegalArgumentException("Оправа не найдена"));
        InventoryLine line = lineRepository.findByInventoryIdAndLocationIdAndVariantId(id, locationId, variantId)
                .orElseGet(() -> newLine(inv, cell.getLocation(), variant, 0));
        int delta = quantity - line.getCountedQty();
        // Ручной ввод хранит заданное количество; previousQty сохраняет значение до ввода.
        if (delta != 0) saveScan(inv, cell.getLocation(), variant, quantity, true, line.getCountedQty(), username, null);
        line.setCountedQty(quantity);
        line.setDiff(quantity - line.getExpectedQty());
        resetCounted(cell);
        return new CountResult("VARIANT", null, quantity, variant, line.getExpectedQty());
    }

    @Transactional
    public void undoLast(Long id, Long locationId, String username) {
        Inventory inv = activeCounting(id);
        InventoryCell cell = requireCell(inv, locationId);
        List<InventoryScan> scans = scanRepository.findLatestActive(id, locationId);
        if (scans.isEmpty()) throw new IllegalStateException("В этой ячейке пока нечего отменять");
        InventoryScan original = scans.get(0);
        InventoryLine line = lineRepository.findByInventoryIdAndLocationIdAndVariantId(id, locationId, original.getVariant().getId())
                .orElseThrow(() -> new IllegalStateException("Строка подсчёта не найдена"));
        int current = line.getCountedQty();
        int restored = original.isManual() ? Objects.requireNonNullElse(original.getPreviousQty(), 0) : current - original.getDelta();
        if (restored < 0) throw new IllegalStateException("Нельзя отменить скан: количество уже изменилось");
        line.setCountedQty(restored);
        line.setDiff(restored - line.getExpectedQty());
        original.setCancelled(true);
        saveScan(inv, cell.getLocation(), original.getVariant(), original.isManual() ? restored - current : -original.getDelta(),
                original.isManual(), current, username, original);
        resetCounted(cell);
    }

    private InventoryLine newLine(Inventory inv, Location cell, Variant variant, int expected) {
        InventoryLine line = new InventoryLine();
        line.setInventory(inv); line.setLocation(cell); line.setVariant(variant);
        line.setExpectedQty(expected); line.setCountedQty(0); line.setDiff(-expected);
        return lineRepository.save(line);
    }

    private void saveScan(Inventory inv, Location location, Variant variant, int delta, boolean manual,
                          Integer previous, String username, InventoryScan reverses) {
        InventoryScan scan = new InventoryScan();
        scan.setInventory(inv); scan.setLocation(location); scan.setVariant(variant); scan.setDelta(delta);
        scan.setManual(manual); scan.setPreviousQty(previous); scan.setUser(user(username));
        scan.setCreatedAt(Instant.now()); scan.setReversesScan(reverses);
        scanRepository.save(scan);
    }

    private void resetCounted(InventoryCell cell) {
        cell.setCounted(false); cell.setCountedBy(null); cell.setCountedAt(null);
        cell.setExcluded(false); cell.setExclusionComment(null);
    }

    private boolean hasDifferentModel(Location location, Long modelId) {
        return stockRepository.findPositiveByLocationIdWithVariant(location.getId()).stream()
                .anyMatch(s -> !s.getVariant().getFrameModel().getId().equals(modelId));
    }

    public record CountResult(String type, String message, int quantity, Variant variant, Integer expectedQty) {}

    @Transactional
    public void markCell(Long id, Long locationId, boolean counted, String username) {
        InventoryCell cell = requireCell(activeCounting(id), locationId);
        cell.setCounted(counted); cell.setExcluded(false); cell.setExclusionComment(null);
        cell.setCountedBy(counted ? user(username) : null); cell.setCountedAt(counted ? Instant.now() : null);
    }

    @Transactional
    public void excludeCell(Long id, Long locationId, String comment, String username) {
        if (comment == null || comment.isBlank()) throw new IllegalArgumentException("Укажите причину, почему ячейку нужно оставить без изменений");
        InventoryCell cell = requireCell(activeCounting(id), locationId);
        cell.setExcluded(true); cell.setCounted(false); cell.setExclusionComment(comment.trim());
        cell.setCountedBy(user(username)); cell.setCountedAt(Instant.now());
    }

    @Transactional
    public void finishCounting(Long id) {
        Inventory inv = activeCounting(id);
        long pending = cellRepository.countPending(id);
        if (pending > 0) throw new IllegalStateException("Остались непосчитанные ячейки: " + pending + ". Отметьте их или исключите с комментарием.");
        Set<Long> excluded = cellRepository.findByInventoryId(id).stream().filter(InventoryCell::isExcluded)
                .map(c -> c.getLocation().getId()).collect(Collectors.toSet());
        for (InventoryLine line : lineRepository.findByInventoryId(id))
            line.setDiff(excluded.contains(line.getLocation().getId()) ? 0 : line.getCountedQty() - line.getExpectedQty());
        inv.setStatus(REVIEW); inv.setReviewAt(Instant.now());
    }

    @Transactional
    public void returnToCounting(Long id, String username) {
        requireManager(user(username));
        Inventory inv = get(id); requireStatus(inv, REVIEW);
        inv.setStatus(COUNTING); inv.setReviewAt(null);
    }

    @Transactional
    public void setLineReason(Long id, Long lineId, Long reasonId, String comment, String username) {
        user(username);
        Inventory inv = get(id); requireStatus(inv, REVIEW);
        InventoryLine line = lineRepository.findById(lineId).orElseThrow(() -> new IllegalArgumentException("Строка расхождения не найдена"));
        if (!line.getInventory().getId().equals(id)) throw new IllegalArgumentException("Строка относится к другой инвентаризации");
        InventoryReason reason = reasonRepository.findById(reasonId).filter(InventoryReason::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Выберите причину из списка"));
        line.setReason(reason); line.setComment(clean(comment));
    }

    @Transactional
    public String post(Long id, String username) {
        AppUser approver = user(username); requireManager(approver);
        Inventory inv = get(id); requireStatus(inv, REVIEW);
        List<InventoryLine> lines = lineRepository.findDetails(id);
        Set<Long> excludedLocations = cellRepository.findByInventoryId(id).stream().filter(InventoryCell::isExcluded)
                .map(c -> c.getLocation().getId()).collect(Collectors.toSet());
        for (InventoryLine line : lines) {
            if (excludedLocations.contains(line.getLocation().getId())) continue;
            if (line.getDiff() != 0 && line.getReason() == null)
                throw new IllegalStateException("Укажите причину для каждого расхождения перед проводкой");
            if (line.getDiff() > 0 && hasDifferentModel(line.getLocation(), line.getVariant().getFrameModel().getId()))
                throw new IllegalStateException("Излишек другой модели в ячейке " + line.getLocation().getCode() + ". Верните документ в подсчёт и исправьте строку.");
        }
        Operation operation = stockService.postInventory(inv, lines, approver);
        inv.setStatus(POSTED); inv.setApprovedBy(approver); inv.setPostedAt(Instant.now());
        inventoryRepository.save(inv);
        return operation.getComment();
    }

    @Transactional
    public void cancel(Long id, String username) {
        AppUser actor = user(username); Inventory inv = get(id);
        if (POSTED.equals(inv.getStatus())) throw new IllegalStateException("Проведённую инвентаризацию нельзя отменить");
        if (CANCELLED.equals(inv.getStatus())) throw new IllegalStateException("Инвентаризация уже отменена");
        if (!Objects.equals(inv.getCreatedBy().getId(), actor.getId())) requireManager(actor);
        inv.setStatus(CANCELLED); inv.setCancelledAt(Instant.now());
    }

    @Transactional(readOnly = true) public List<InventoryLine> lines(Long id) { return lineRepository.findDetails(id); }
    @Transactional(readOnly = true) public List<InventoryCell> cells(Long id) { return cellRepository.findByInventoryIdOrderByLocationCode(id); }
    @Transactional(readOnly = true) public List<InventoryScan> scans(Long id) { return scanRepository.findDetails(id); }
    @Transactional(readOnly = true) public List<InventoryReason> reasons() { return reasonRepository.findByActiveTrueOrderByName(); }
    @Transactional(readOnly = true) public long pending(Long id) { return cellRepository.countPending(id); }

    @Transactional(readOnly = true)
    public Set<Long> excludedLocationIds(Long id) {
        return cellRepository.findByInventoryId(id).stream().filter(InventoryCell::isExcluded)
                .map(c -> c.getLocation().getId()).collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public AreaPreview preview(String type, Long areaId, String rack, Integer shelf) {
        List<Location> cells = resolveCells(type, areaId, rack, shelf);
        if (cells.isEmpty()) return new AreaPreview(0, 0);
        List<Long> ids = cells.stream().map(Location::getId).toList();
        long variants = stockRepository.findPositiveForLocations(ids).stream().map(s -> s.getVariant().getId()).distinct().count();
        return new AreaPreview(cells.size(), variants);
    }

    public record AreaPreview(int cells, long variants) {}
}
