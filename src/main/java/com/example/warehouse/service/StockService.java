package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class StockService {

    private final StockRepository stockRepository;
    private final OperationRepository operationRepository;
    private final MovementRepository movementRepository;
    private final LocationRepository locationRepository;
    private final VariantRepository variantRepository;
    private final InventoryCellRepository inventoryCellRepository;

    @Transactional
    public OperationWithWarning receiveStock(Variant variant, Location location, int qty, AppUser user, String comment) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше 0");
        }
        String inventoryWarning = inventoryWarning(location);
        validateCellForModel(location, variant.getFrameModel());

        Operation operation = new Operation();
        operation.setType("RECEIPT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationTo(location);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        createMovementAndApplyStock(operation, variant, location, qty);
        return new OperationWithWarning(operation, inventoryWarning);
    }

    /**
     * Выгрузка (SHIPMENT): одна операция на весь документ, по движению на каждую строку.
     * Всё в одной транзакции: при любой ошибке (мало остатка, чужая модель в ячейке)
     * откатывается целиком — частичных списаний не бывает.
     *
     * Строка line: вариант, ячейка списания, количество. Один вариант можно списывать
     * несколькими строками из разных ячеек. Ключ строки — пара «вариант + ячейка»:
     * дубли пар в запросе сливаются (количества суммируются) и проверяются вместе,
     * превышение остатка пары отклоняется понятным сообщением.
     */
    @Transactional
    public OperationWithWarning shipStock(List<ShipmentLine> lines, AppUser user, String recipient, String comment) {
        return shipStock(lines, user, null, recipient, comment);
    }

    /**
     * Выгрузка с привязкой к магазину из справочника: store_id в операции (V3) плюс
     * свободный текст recipient, который никуда не пропадает (миграция V8).
     * Магазин необязателен: выгрузку можно оформить и без него, как раньше.
     */
    @Transactional
    public OperationWithWarning shipStock(List<ShipmentLine> lines, AppUser user, Store store,
                                        String recipient, String comment) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Выгрузка пуста: добавьте хотя бы одну позицию");
        }
        // Дубли «вариант + ячейка» сливаем до проверки и записи: остаток проверяется по паре в сумме.
        Map<String, ShipmentLine> mergedByKey = new LinkedHashMap<>();
        for (ShipmentLine line : lines) {
            if (line.qty() <= 0) {
                throw new IllegalArgumentException("Количество должно быть больше 0");
            }
            if (line.variant() == null || line.location() == null) {
                throw new IllegalArgumentException("В строке выгрузки не указаны товар или ячейка");
            }
            String key = line.variant().getId() + ":" + line.location().getId();
            mergedByKey.merge(key, line,
                    (a, b) -> new ShipmentLine(a.variant(), a.location(), a.qty() + b.qty()));
        }
        List<ShipmentLine> effectiveLines = List.copyOf(mergedByKey.values());

        List<String> inventoryWarnings = inventoryWarnings(effectiveLines.stream().map(ShipmentLine::location).toList());
        for (ShipmentLine line : effectiveLines) {
            int available = availableQty(line.variant(), line.location());
            if (line.qty() > available) {
                throw new IllegalStateException(String.format(
                        "Недостаточно остатка: %s %s в ячейке %s есть %d шт., нужно %d шт.",
                        line.variant().getFrameModel().getCode(),
                        line.variant().getColorsLabel(),
                        line.location().getCode(), available, line.qty()));
            }
        }

        Operation operation = new Operation();
        operation.setType("SHIPMENT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setStore(store);
        operation.setRecipient(recipient != null && !recipient.isBlank() ? recipient.trim() : null);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        for (ShipmentLine line : effectiveLines) {
            createMovementAndApplyStock(operation, line.variant(), line.location(), -line.qty());
        }
        return new OperationWithWarning(operation, joinWarnings(inventoryWarnings));
    }

    /** Строка выгрузки: вариант, ячейка списания, количество. */
    public record ShipmentLine(Variant variant, Location location, int qty) {
    }

    /** Доступный остаток варианта в конкретной ячейке (чемоданы и витрина сюда не попадают). */
    public int availableQty(Variant variant, Location location) {
        String type = location.getType() == null ? "" : location.getType();
        if ("SUITCASE".equals(type) || "SHOWCASE".equals(type)) {
            return 0;
        }
        return stockRepository.findByVariantIdAndLocationId(variant.getId(), location.getId())
                .map(Stock::getQty)
                .orElse(0);
    }

    @Transactional
    public OperationWithWarning clearCell(Location location, AppUser user, String comment) {
        String inventoryWarning = inventoryWarning(location);
        List<Stock> cellStocks = stockRepository.findPositiveByLocationId(location.getId());
        if (cellStocks.isEmpty()) {
            throw new IllegalStateException("Ячейка уже пуста");
        }

        Operation operation = new Operation();
        operation.setType("CLEAR_CELL");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationFrom(location);
        operation.setComment(comment != null ? comment : "Очистка ячейки " + location.getCode());
        operation = operationRepository.save(operation);

        for (Stock s : cellStocks) {
            createMovementAndApplyStock(operation, s.getVariant(), location, -s.getQty());
        }

        return new OperationWithWarning(operation, inventoryWarning);
    }

    @Transactional
    public OperationWithWarning archiveCell(Location location) {
        String inventoryWarning = inventoryWarning(location);
        if (!"SHELF".equals(location.getType())) throw new IllegalArgumentException("Архивировать можно только ячейку склада");
        if (stockRepository.sumQtyByLocationId(location.getId()) > 0)
            throw new IllegalStateException("Нельзя архивировать ячейку с ненулевым остатком. Сначала оформите операцию очистки.");
        location.setArchived(true);
        locationRepository.save(location);
        return new OperationWithWarning(null, inventoryWarning);
    }

    @Transactional
    public OperationWithWarning moveStock(Variant variant, Location from, Location to, int qty, AppUser user, String comment) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше 0");
        }
        if (from.getId().equals(to.getId())) {
            throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");
        }
        List<String> inventoryWarnings = inventoryWarnings(List.of(from, to));
        validateCellForModel(to, variant.getFrameModel());

        Operation operation = new Operation();
        operation.setType("MOVE");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationFrom(from);
        operation.setLocationTo(to);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        createMovementAndApplyStock(operation, variant, from, -qty);
        createMovementAndApplyStock(operation, variant, to, qty);
        return new OperationWithWarning(operation, joinWarnings(inventoryWarnings));
    }

    @Transactional
    public OperationWithWarning adjustStock(Variant variant, Location location, int delta, String reason, AppUser user, String comment) {
        if (delta == 0) {
            throw new IllegalArgumentException("Дельта не может быть нулевой");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Причина корректировки обязательна");
        }
        String inventoryWarning = inventoryWarning(location);
        if (delta > 0) {
            validateCellForModel(location, variant.getFrameModel());
        }

        Operation operation = new Operation();
        operation.setType("ADJUSTMENT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setReason(reason);
        operation.setComment(comment);
        if (delta > 0) {
            operation.setLocationTo(location);
        } else {
            operation.setLocationFrom(location);
        }
        operation = operationRepository.save(operation);

        createMovementAndApplyStock(operation, variant, location, delta);
        return new OperationWithWarning(operation, inventoryWarning);
    }

    @Transactional
    public OperationWithWarning reverseOperation(Long operationId, AppUser user, String comment) {
        Operation original = operationRepository.findById(operationId)
                .orElseThrow(() -> new IllegalArgumentException("Операция не найдена: " + operationId));

        if (original.getReverses() != null) {
            throw new IllegalStateException("Нельзя отменить операцию отмены");
        }
        if (operationRepository.existsByReversesId(operationId)) {
            throw new IllegalStateException("Операция уже была отменена");
        }

        List<Movement> movements = movementRepository.findByOperationId(operationId);
        if (movements.isEmpty()) {
            throw new IllegalStateException("У операции нет движений для отмены");
        }
        List<String> inventoryWarnings = inventoryWarnings(movements.stream().map(Movement::getLocation).toList());

        // Проверяем, что обратные движения не приведут к отрицательным остаткам или нарушению правил ячейки
        for (Movement m : movements) {
            int reverseDelta = -m.getDelta();
            if (reverseDelta > 0) {
                validateCellForModel(m.getLocation(), m.getVariant().getFrameModel());
            }
        }

        Operation reverseOp = new Operation();
        reverseOp.setType("REVERSE");
        reverseOp.setCreatedAt(Instant.now());
        reverseOp.setUser(user);
        reverseOp.setReverses(original);
        reverseOp.setLocationFrom(original.getLocationTo());
        reverseOp.setLocationTo(original.getLocationFrom());
        reverseOp.setComment(comment != null ? comment : "Отмена операции #" + original.getId());
        reverseOp = operationRepository.save(reverseOp);

        for (Movement m : movements) {
            createMovementAndApplyStock(reverseOp, m.getVariant(), m.getLocation(), -m.getDelta());
        }

        return new OperationWithWarning(reverseOp, joinWarnings(inventoryWarnings));
    }

    private void createMovementAndApplyStock(Operation operation, Variant variant, Location location, int delta) {
        markInventoryMovements(List.of(location));
        Movement movement = new Movement();
        movement.setOperation(operation);
        movement.setVariant(variant);
        movement.setLocation(location);
        movement.setDelta(delta);
        movementRepository.save(movement);

        if (delta > 0) {
            stockRepository.upsertQty(variant.getId(), location.getId(), delta);
        } else {
            int updated = stockRepository.updateQtyAtomically(variant.getId(), location.getId(), delta);
            if (updated == 0) {
                throw new IllegalStateException(
                        "Недостаточно остатка в ячейке " + location.getCode() +
                        " для варианта " + variant.getFrameModel().getCode() +
                        " (требуется уменьшить на " + (-delta) + ")"
                );
            }
        }
    }

    /** Единая точка мягкого предупреждения обо всех ячейках, затрагиваемых обычными движениями. */
    private String inventoryWarning(Location location) {
        List<String> warnings = inventoryWarnings(List.of(location));
        return warnings.isEmpty() ? null : String.join(" ", warnings);
    }

    private List<String> inventoryWarnings(List<Location> locations) {
        List<Long> shelfIds = locations.stream().filter(Objects::nonNull)
                .filter(l -> "SHELF".equals(l.getType())).map(Location::getId).distinct().sorted().toList();
        if (shelfIds.isEmpty()) return List.of();
        locationRepository.lockByIds(shelfIds);
        List<InventoryCell> active = inventoryCellRepository.findActiveForLocations(shelfIds);
        List<String> result = new ArrayList<>();
        for (InventoryCell cell : active) {
            result.add(inventoryWarningText(cell));
        }
        return result;
    }

    private static String inventoryWarningText(InventoryCell cell) {
        Inventory inventory = cell.getInventory();
        var opener = inventory.getStartedBy() != null ? inventory.getStartedBy() : inventory.getCreatedBy();
        String name = opener.getFullName() == null || opener.getFullName().isBlank() ? opener.getUsername() : opener.getFullName();
        return "Ячейка " + cell.getLocation().getCode() + " сейчас в инвентаризации №" + inventory.getNumber()
                + " (" + name + "). Движение проведено, ячейку нужно будет пересчитать.";
    }

    private static String joinWarnings(List<String> warnings) {
        return warnings == null || warnings.isEmpty() ? null : String.join(" ", warnings);
    }

    /** Фиксирует, что ячейка уже начала считаться и ещё не отмечена. Вызывается после успешного изменения остатка. */
    private void markInventoryMovements(List<Location> locations) {
        List<Long> shelfIds = locations.stream().filter(Objects::nonNull)
                .filter(l -> "SHELF".equals(l.getType())).map(Location::getId).distinct().sorted().toList();
        if (shelfIds.isEmpty()) return;
        locationRepository.lockByIds(shelfIds);
        for (InventoryCell cell : inventoryCellRepository.findActiveForLocations(shelfIds)) {
            if (cell.getCountStartedAt() != null && !cell.isCounted() && !cell.isExcluded()) {
                cell.setHadMovementsDuringCount(true);
                inventoryCellRepository.saveAndFlush(cell);
            }
        }
    }

    public record OperationWithWarning(Operation operation, String warning) {}

    /**
     * Проводка инвентаризации: расхождение зафиксировано при отметке ячейки,
     * поэтому дельта равна counted − expected и применяется к текущему остатку атомарно.
     */
    @Transactional
    public Operation postInventory(Inventory inventory, List<InventoryCell> inventoryCells, List<InventoryLine> lines, AppUser approver) {
        List<Long> cellIds = inventoryCells.stream().map(c -> c.getLocation().getId()).distinct().sorted().toList();
        locationRepository.lockByIds(cellIds);
        inventoryCells = inventoryCellRepository.lockByInventoryId(inventory.getId());
        Set<Long> excludedLocations = inventoryCells.stream().filter(InventoryCell::isExcluded)
                .map(c -> c.getLocation().getId()).collect(java.util.stream.Collectors.toSet());
        // Только отмеченные ячейки участвуют в проводке. Исключённые полностью игнорируются.
        List<Long> includedLocationIds = inventoryCells.stream()
                .filter(c -> !c.isExcluded()).map(c -> c.getLocation().getId()).toList();
        Map<String, InventoryLine> effective = new LinkedHashMap<>();
        for (InventoryLine line : lines) {
            if (excludedLocations.contains(line.getLocation().getId())) continue;
            if (!includedLocationIds.contains(line.getLocation().getId())) continue;
            effective.put(line.getLocation().getId() + ":" + line.getVariant().getId(), line);
        }
        Map<Long, Set<Long>> countedModelsByCell = new LinkedHashMap<>();
        for (InventoryLine line : effective.values()) {
            if (line.getCountedQty() > 0) countedModelsByCell
                    .computeIfAbsent(line.getLocation().getId(), ignored -> new java.util.HashSet<>())
                    .add(line.getVariant().getFrameModel().getId());
        }
        if (countedModelsByCell.values().stream().anyMatch(models -> models.size() > 1)) {
            throw new IllegalStateException("В одной ячейке нельзя оставить оправы разных моделей. Исправьте подсчёт перед проводкой.");
        }
        Operation operation = new Operation();
        operation.setType("INVENTORY"); operation.setCreatedAt(Instant.now()); operation.setUser(approver);
        operation.setInventory(inventory); operation.setComment(null);
        operation = operationRepository.save(operation);
        List<InventoryLine> postingOrder = new ArrayList<>(effective.values());
        postingOrder.sort(Comparator.comparingInt((InventoryLine line) -> line.getCountedQty() - line.getExpectedQty() > 0 ? 1 : 0));
        for (InventoryLine line : postingOrder) {
            int delta = line.getDiff();
            if (delta != 0) createInventoryMovementAndApplyStock(operation, line.getVariant(), line.getLocation(), delta);
        }
        return operation;
    }

    /** Специальная версия для инвентаризации: не помечает саму инвентаризацию как «движение во время подсчёта». */
    private void createInventoryMovementAndApplyStock(Operation operation, Variant variant, Location location, int delta) {
        Movement movement = new Movement();
        movement.setOperation(operation);
        movement.setVariant(variant);
        movement.setLocation(location);
        movement.setDelta(delta);
        movementRepository.save(movement);
        if (delta > 0) stockRepository.upsertQty(variant.getId(), location.getId(), delta);
        else {
            int updated = stockRepository.updateQtyAtomically(variant.getId(), location.getId(), delta);
            if (updated == 0) throw new IllegalStateException("Недостаточно текущего остатка в ячейке " + location.getCode()
                    + " для варианта " + variant.getFrameModel().getCode() + ". Проведите инвентаризацию заново или верните документ в подсчёт и пересчитайте ячейку.");
        }
    }

    public void validateCellForModel(Location location, FrameModel model) {
        if (!"SHELF".equals(location.getType())) {
            return;
        }
        List<Stock> positiveStocks = stockRepository.findPositiveByLocationId(location.getId());
        for (Stock s : positiveStocks) {
            if (!s.getVariant().getFrameModel().getId().equals(model.getId())) {
                throw new IllegalStateException(
                        "В ячейке " + location.getCode() + " уже находится другая модель: " +
                        s.getVariant().getFrameModel().getCode() + ". Правило склада: 1 ячейка = 1 модель."
                );
            }
        }
    }

    public Optional<Location> findRecommendedCell(FrameModel model, Long excludeLocationId) {
        List<Stock> stocks = stockRepository.findAllWithPositiveQty();
        return stocks.stream()
                .filter(s -> s.getVariant().getFrameModel().getId().equals(model.getId()))
                .filter(s -> excludeLocationId == null || !s.getLocation().getId().equals(excludeLocationId))
                .findFirst()
                .map(Stock::getLocation);
    }

    public List<Location> getAllCells(Long warehouseId) {
        return locationRepository.findByWarehouseIdAndTypeAndArchivedFalse(warehouseId, "SHELF");
    }

    public List<StockReconciliationProjection> checkDiscrepancies() {
        return stockRepository.findDiscrepancies();
    }
}
