package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    @Transactional
    public Operation receiveStock(Variant variant, Location location, int qty, AppUser user, String comment) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше 0");
        }
        lockCellForModel(location, variant.getFrameModel());

        Operation operation = new Operation();
        operation.setType("RECEIPT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationTo(location);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        createMovementAndApplyStock(operation, variant, location, qty);
        return operation;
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
    public Operation shipStock(List<ShipmentLine> lines, AppUser user, String recipient, String comment) {
        return shipStock(lines, user, null, recipient, comment);
    }

    /**
     * Выгрузка с привязкой к магазину из справочника: store_id в операции (V3) плюс
     * свободный текст recipient, который никуда не пропадает (миграция V8).
     * Магазин необязателен: выгрузку можно оформить и без него, как раньше.
     */
    @Transactional
    public Operation shipStock(List<ShipmentLine> lines, AppUser user, Store store,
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

        lockCellsForShipments(effectiveLines);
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
        return operation;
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
    public Operation clearCell(Location location, AppUser user, String comment) {
        lockCell(location);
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

        return operation;
    }

    @Transactional
    public void archiveCell(Location location) {
        lockCell(location);
        if (!"SHELF".equals(location.getType())) throw new IllegalArgumentException("Архивировать можно только ячейку склада");
        if (stockRepository.sumQtyByLocationId(location.getId()) > 0)
            throw new IllegalStateException("Нельзя архивировать ячейку с ненулевым остатком. Сначала оформите операцию очистки.");
        location.setArchived(true);
        locationRepository.save(location);
    }

    @Transactional
    public Operation moveStock(Variant variant, Location from, Location to, int qty, AppUser user, String comment) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше 0");
        }
        if (from.getId().equals(to.getId())) {
            throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");
        }
        lockCells(List.of(from, to));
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
        return operation;
    }

    @Transactional
    public Operation adjustStock(Variant variant, Location location, int delta, String reason, AppUser user, String comment) {
        if (delta == 0) {
            throw new IllegalArgumentException("Дельта не может быть нулевой");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Причина корректировки обязательна");
        }
        lockCell(location);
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
        return operation;
    }

    @Transactional
    public Operation reverseOperation(Long operationId, AppUser user, String comment) {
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
        lockCells(movements.stream().map(Movement::getLocation).toList());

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

        return reverseOp;
    }

    private void createMovementAndApplyStock(Operation operation, Variant variant, Location location, int delta) {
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

    /** Пессимистичная блокировка ячеек для проверки правила «одна ячейка = одна модель» без гонок. */
    private void lockCell(Location location) {
        if (location == null || !"SHELF".equals(location.getType())) return;
        locationRepository.lockByIds(List.of(location.getId()));
    }

    private void lockCells(List<Location> locations) {
        List<Long> ids = locations.stream().filter(Objects::nonNull)
                .filter(location -> "SHELF".equals(location.getType()))
                .map(Location::getId).distinct().sorted().toList();
        if (!ids.isEmpty()) locationRepository.lockByIds(ids);
    }

    private void lockCellForModel(Location location, FrameModel model) {
        lockCell(location);
        validateCellForModel(location, model);
    }

    private void lockCellsForShipments(List<ShipmentLine> lines) {
        lockCells(lines.stream().map(ShipmentLine::location).toList());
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

    /** Перемещение конкретного варианта из одной ячейки в другую. */
    @Transactional
    public Operation transferVariant(Variant variant, Location from, Location to, int qty, AppUser user, String comment) {
        if (qty <= 0) throw new IllegalArgumentException("Количество должно быть больше 0");
        if (from.getId().equals(to.getId())) throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");

        lockCells(List.of(from, to));
        validateCellForModel(to, variant.getFrameModel()); // Проверка: 1 ячейка = 1 модель

        int available = availableQty(variant, from);
        if (qty > available) {
            throw new IllegalStateException("Недостаточно остатка в исходной ячейке: доступно " + available + ", запрошено " + qty);
        }

        Operation operation = new Operation();
        operation.setType("TRANSFER");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationFrom(from);
        operation.setLocationTo(to);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        createMovementAndApplyStock(operation, variant, from, -qty);
        createMovementAndApplyStock(operation, variant, to, qty);
        return operation;
    }

    /** Перемещение ВСЕГО содержимого исходной ячейки в целевую. */
    @Transactional
    public Operation transferWholeCell(Location from, Location to, AppUser user, String comment) {
        lockCells(List.of(from, to));
        List<Stock> stocksFrom = stockRepository.findPositiveByLocationId(from.getId());
        if (stocksFrom.isEmpty()) throw new IllegalArgumentException("Исходная ячейка пуста");

        List<Stock> stocksTo = stockRepository.findPositiveByLocationId(to.getId());
        if (!stocksTo.isEmpty()) {
            Long modelFrom = stocksFrom.get(0).getVariant().getFrameModel().getId();
            Long modelTo = stocksTo.get(0).getVariant().getFrameModel().getId();
            if (!modelFrom.equals(modelTo)) {
                throw new IllegalStateException("Целевая ячейка занята другой моделью (" +
                        stocksTo.get(0).getVariant().getFrameModel().getCode() + "). Используйте режим 'Поменять местами'.");
            }
        }

        Operation operation = new Operation();
        operation.setType("TRANSFER");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationFrom(from);
        operation.setLocationTo(to);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        for (Stock s : stocksFrom) {
            createMovementAndApplyStock(operation, s.getVariant(), from, -s.getQty());
            createMovementAndApplyStock(operation, s.getVariant(), to, s.getQty());
        }
        return operation;
    }

    /** Атомарный обмен содержимым двух ячеек (Swap). */
    @Transactional
    public Operation swapCells(Location a, Location b, AppUser user, String comment) {
        if (a.getId().equals(b.getId())) throw new IllegalArgumentException("Ячейки совпадают");
        lockCells(List.of(a, b));

        List<Stock> stocksA = stockRepository.findPositiveByLocationId(a.getId());
        List<Stock> stocksB = stockRepository.findPositiveByLocationId(b.getId());

        if (stocksA.isEmpty() && stocksB.isEmpty()) {
            throw new IllegalArgumentException("Обе ячейки пусты, обмен не имеет смысла");
        }

        Operation operation = new Operation();
        operation.setType("SWAP");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setLocationFrom(a);
        operation.setLocationTo(b);
        operation.setComment((comment != null ? comment + " | " : "") + "Атомарный обмен содержимым ячеек");
        operation = operationRepository.save(operation);

        // 1. Сначала вычитаем всё из обеих ячеек (чтобы updateQtyAtomically не упал из-за < 0)
        for (Stock s : stocksA) {
            createMovementAndApplyStock(operation, s.getVariant(), a, -s.getQty());
        }
        for (Stock s : stocksB) {
            createMovementAndApplyStock(operation, s.getVariant(), b, -s.getQty());
        }

        // 2. Затем добавим содержимое A в B, а содержимое B в A
        for (Stock s : stocksA) {
            createMovementAndApplyStock(operation, s.getVariant(), b, s.getQty());
        }
        for (Stock s : stocksB) {
            createMovementAndApplyStock(operation, s.getVariant(), a, s.getQty());
        }

        return operation;
    }

    public List<StockReconciliationProjection> checkDiscrepancies() {
        return stockRepository.findDiscrepancies();
    }
}
