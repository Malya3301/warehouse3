package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;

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
        if (qty <= 0) throw new IllegalArgumentException("Количество должно быть больше 0");
        lockCell(location);
        validateCellForVariant(location, variant);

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
     * Правило совместимости ячейки: оправы и аксессуары вместе лежать не могут.
     * Для оправ дополнительно действует правило «1 ячейка = 1 модель».
     * Для аксессуаров ограничения по модели пока нет.
     */
    public void validateCellForVariant(Location location, Variant variant) {
        if (!"SHELF".equals(location.getType())) return;
        boolean incomingIsAccessory = variant.isAccessory();
        for (Stock s : stockRepository.findPositiveByLocationId(location.getId())) {
            boolean storedIsAccessory = s.getVariant().isAccessory();
            if (incomingIsAccessory != storedIsAccessory) {
                throw new IllegalStateException(
                        "В ячейке " + location.getCode() + " лежат " +
                                (storedIsAccessory ? "аксессуары" : "оправы") +
                                ", а вы кладёте " + (incomingIsAccessory ? "аксессуар" : "оправу") +
                                ". Смешивать их в одной ячейке нельзя.");
            }
        }
        if (!incomingIsAccessory) {
            validateCellForModel(location, variant.getFrameModel());
        }
    }

    @Transactional
    public Operation shipStock(List<ShipmentLine> lines, AppUser user, String recipient, String comment) {
        return shipStock(lines, user, null, recipient, comment);
    }

    @Transactional
    public Operation shipStock(List<ShipmentLine> lines, AppUser user, Store store,
                               String recipient, String comment) {
        return shipStock(lines, user, store, recipient, comment, null);
    }

    @Transactional
    public Operation shipStock(List<ShipmentLine> lines, AppUser user, Store store,
                               String recipient, String comment, UUID requestKey) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Выгрузка пуста: добавьте хотя бы одну позицию");
        }
        Map<String, ShipmentLine> mergedByKey = new LinkedHashMap<>();
        for (ShipmentLine line : lines) {
            if (line.qty() <= 0) throw new IllegalArgumentException("Количество должно быть больше 0");
            if (line.variant() == null || line.location() == null) {
                throw new IllegalArgumentException("В строке выгрузки не указаны товар или ячейка");
            }
            String key = line.variant().getId() + ":" + line.location().getId();
            mergedByKey.merge(key, line,
                    (a, b) -> {
                        long total = (long) a.qty() + b.qty();
                        if (total > Integer.MAX_VALUE) {
                            throw new IllegalArgumentException("Суммарное количество товара слишком велико.");
                        }
                        return new ShipmentLine(a.variant(), a.location(), (int) total);
                    });
        }
        List<ShipmentLine> effectiveLines = List.copyOf(mergedByKey.values());

        lockCellsForShipments(effectiveLines);
        if (requestKey != null) {
            var replay = operationRepository.findByUserIdAndShipmentRequestKey(user.getId(), requestKey);
            if (replay.isPresent()) return replay.get();
        }
        for (ShipmentLine line : effectiveLines) {
            if (line.variant().isArchived()) throw new IllegalArgumentException("Товар в архиве.");
            int available = availableQty(line.variant(), line.location());
            if (line.qty() > available) {
                throw new IllegalStateException(String.format(
                        "Недостаточно остатка: %s %s в ячейке %s есть %d шт., нужно %d шт.",
                        line.variant().getDisplayName(),
                        line.variant().getColorsLabel(),
                        line.location().getCode(), available, line.qty()));
            }
        }

        Operation operation = new Operation();
        operation.setType("SHIPMENT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setStore(store);
        operation.setShipmentRequestKey(requestKey);
        operation.setRecipient(recipient != null && !recipient.isBlank() ? recipient.trim() : null);
        operation.setComment(comment);
        operation = operationRepository.save(operation);

        for (ShipmentLine line : effectiveLines) {
            createMovementAndApplyStock(operation, line.variant(), line.location(), -line.qty());
        }
        return operation;
    }

    public record ShipmentLine(Variant variant, Location location, int qty) {}

    private int availableQty(Variant variant, Location location) {
        if (location.isArchived() || "SUITCASE".equals(location.getType())
                || locationRepository.existsShowcaseLocation(location.getId())) return 0;
        return storedQty(variant, location);
    }

    private int storedQty(Variant variant, Location location) {
        return stockRepository.findByVariantIdAndLocationId(variant.getId(), location.getId())
                .map(Stock::getQty).orElse(0);
    }

    @Transactional
    public Operation clearCell(Location location, AppUser user, String comment) {
        lockCell(location);
        List<Stock> cellStocks = stockRepository.findPositiveByLocationId(location.getId());
        if (cellStocks.isEmpty()) throw new IllegalStateException("Ячейка уже пуста");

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
            throw new IllegalStateException("Нельзя архивировать ячейку с ненулевым остатком.");
        location.setArchived(true);
        locationRepository.save(location);
    }

    @Transactional
    public Operation moveStock(Variant variant, Location from, Location to, int qty, AppUser user, String comment) {
        if (qty <= 0) throw new IllegalArgumentException("Количество должно быть больше 0");
        if (from.getId().equals(to.getId())) throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");
        lockCells(List.of(from, to));
        validateCellForVariant(to, variant);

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
        if (delta == 0) throw new IllegalArgumentException("Дельта не может быть нулевой");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Причина корректировки обязательна");
        lockCell(location);
        if (delta > 0) validateCellForVariant(location, variant);

        Operation operation = new Operation();
        operation.setType("ADJUSTMENT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setReason(reason);
        operation.setComment(comment);
        if (delta > 0) operation.setLocationTo(location);
        else operation.setLocationFrom(location);
        operation = operationRepository.save(operation);

        createMovementAndApplyStock(operation, variant, location, delta);
        return operation;
    }

    @Transactional
    public Operation reverseOperation(Long operationId, AppUser user, String comment) {
        Operation original = operationRepository.findByIdForUpdate(operationId)
                .orElseThrow(() -> new IllegalArgumentException("Операция не найдена: " + operationId));
        if (original.getReverses() != null) throw new IllegalStateException("Нельзя отменить операцию отмены");
        if (operationRepository.existsByReversesId(operationId)) throw new IllegalStateException("Операция уже была отменена");

        List<Movement> movements = movementRepository.findByOperationId(operationId);
        if (movements.isEmpty()) throw new IllegalStateException("У операции нет движений для отмены");
        lockCells(movements.stream().map(Movement::getLocation).toList());

        for (Movement m : movements) {
            if (-m.getDelta() > 0) validateCellForVariant(m.getLocation(), m.getVariant());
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
            createMovementAndApplyStock(reverseOp, m.getVariant(), m.getLocation(), -m.getDelta(), m.getUnitCost());
        }
        return reverseOp;
    }

    private void createMovementAndApplyStock(Operation operation, Variant variant, Location location, int delta) {
        BigDecimal unitCost = variantRepository.findCurrentUnitCost(variant.getId());
        createMovementAndApplyStock(operation, variant, location, delta, unitCost);
    }

    private void createMovementAndApplyStock(Operation operation, Variant variant, Location location, int delta,
                                             BigDecimal unitCost) {
        Movement movement = new Movement();
        movement.setOperation(operation);
        movement.setVariant(variant);
        movement.setLocation(location);
        movement.setDelta(delta);
        movement.setUnitCost(unitCost);
        movementRepository.save(movement);

        if (delta > 0) {
            if (stockRepository.upsertQty(variant.getId(), location.getId(), delta) == 0)
                throw new IllegalStateException("Место хранения в архиве. Выберите другое.");
        } else {
            int updated = stockRepository.updateQtyAtomically(variant.getId(), location.getId(), delta);
            if (updated == 0) {
                throw new IllegalStateException(
                        "Недостаточно остатка в ячейке " + location.getCode() +
                                " для " + variant.getDisplayName() +
                                " (требуется уменьшить на " + (-delta) + ")");
            }
        }
    }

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

    private void lockCellsForShipments(List<ShipmentLine> lines) {
        lockCells(lines.stream().map(ShipmentLine::location).toList());
    }

    public void validateCellForModel(Location location, FrameModel model) {
        if (!"SHELF".equals(location.getType())) return;
        List<Stock> positiveStocks = stockRepository.findPositiveByLocationId(location.getId());
        for (Stock s : positiveStocks) {
            Variant v = s.getVariant();
            if (v.isAccessory() || !v.getFrameModel().getId().equals(model.getId())) {
                throw new IllegalStateException(
                        "В ячейке " + location.getCode() + " уже находится " +
                                (v.isAccessory() ? "аксессуар" : "другая модель: " + v.getFrameModel().getCode()) +
                                ". Правило склада: 1 ячейка = 1 модель."
                );
            }
        }
    }

    public Optional<Location> findRecommendedCell(FrameModel model, Long excludeLocationId) {
        List<Stock> stocks = stockRepository.findAllWithPositiveQty();
        return stocks.stream()
                .filter(s -> !s.getVariant().isAccessory())
                .filter(s -> s.getVariant().getFrameModel().getId().equals(model.getId()))
                .filter(s -> excludeLocationId == null || !s.getLocation().getId().equals(excludeLocationId))
                .findFirst().map(Stock::getLocation);
    }

    public List<Location> getAllCells(Long warehouseId) {
        return locationRepository.findByWarehouseIdAndTypeAndArchivedFalse(warehouseId, "SHELF");
    }

    @Transactional
    public void moveSample(long source, long target, long variantId, AppUser user) {
        var places = locationRepository.lockByIds(List.of(source, target));
        if (places.size() != 2 || places.stream().anyMatch(Location::isArchived))
            throw new IllegalArgumentException("Выберите два разных действующих места хранения.");
        Location from = places.get(0).getId() == source ? places.get(0) : places.get(1);
        Location to = places.get(0) == from ? places.get(1) : places.get(0);
        if (!from.isShowcase() && !to.isShowcase() && !"SUITCASE".equals(from.getType()) && !"SUITCASE".equals(to.getType()))
            throw new IllegalArgumentException("Выберите витрину или чемодан для образца.");
        Variant variant = variantRepository.findById(variantId)
                .orElseThrow(() -> new IllegalArgumentException("Вариант не найден."));
        if (to.isShowcase()) {
            variantRepository.lockSampleVariant(variantId);
            if (stockRepository.alreadyOnShowcase(variantId, source) || (from.isShowcase() && storedQty(variant, from) > 1))
                throw new IllegalArgumentException("Этот вариант уже представлен на витрине.");
        }
        transferVariant(variant, from, to, 1, user, "Перемещение образца");
    }

    @Transactional
    public Operation transferVariant(Variant variant, Location from, Location to, int qty, AppUser user, String comment) {
        if (qty <= 0) throw new IllegalArgumentException("Количество должно быть больше 0");
        if (from.getId().equals(to.getId())) throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");

        lockCells(List.of(from, to));
        validateCellForVariant(to, variant); // <-- исправлено: раньше было validateCellForModel

        int available = storedQty(variant, from);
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

    @Transactional
    public Operation transferWholeCell(Location from, Location to, AppUser user, String comment) {
        if (from.getId().equals(to.getId())) throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");
        lockCells(List.of(from, to));
        List<Stock> stocksFrom = stockRepository.findPositiveByLocationId(from.getId());
        if (stocksFrom.isEmpty()) throw new IllegalArgumentException("Исходная ячейка пуста");

        List<Stock> stocksTo = stockRepository.findPositiveByLocationId(to.getId());
        if (!stocksTo.isEmpty()) {
            Variant firstFrom = stocksFrom.get(0).getVariant();
            Variant firstTo = stocksTo.get(0).getVariant();
            // Смешивать аксессуары с оправами нельзя
            if (firstFrom.isAccessory() != firstTo.isAccessory()) {
                throw new IllegalStateException("Целевая ячейка занята " +
                        (firstTo.isAccessory() ? "аксессуарами" : "оправами") +
                        ". Используйте режим 'Поменять местами'.");
            }
            // Для оправ проверяем правило 1 ячейка = 1 модель
            if (!firstFrom.isAccessory()) {
                Long modelFrom = firstFrom.getFrameModel().getId();
                Long modelTo = firstTo.getFrameModel().getId();
                if (!modelFrom.equals(modelTo)) {
                    throw new IllegalStateException("Целевая ячейка занята другой моделью (" +
                            firstTo.getFrameModel().getCode() + "). Используйте режим 'Поменять местами'.");
                }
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

        for (Stock s : stocksA) createMovementAndApplyStock(operation, s.getVariant(), a, -s.getQty());
        for (Stock s : stocksB) createMovementAndApplyStock(operation, s.getVariant(), b, -s.getQty());
        for (Stock s : stocksA) createMovementAndApplyStock(operation, s.getVariant(), b, s.getQty());
        for (Stock s : stocksB) createMovementAndApplyStock(operation, s.getVariant(), a, s.getQty());

        return operation;
    }

    public List<StockReconciliationProjection> checkDiscrepancies() {
        return stockRepository.findDiscrepancies();
    }
}
