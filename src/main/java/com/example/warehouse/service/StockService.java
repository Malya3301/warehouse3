package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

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
        validateCellForModel(location, variant.getFrameModel());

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

    @Transactional
    public Operation clearCell(Location location, AppUser user, String comment) {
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
    public Operation moveStock(Variant variant, Location from, Location to, int qty, AppUser user, String comment) {
        if (qty <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше 0");
        }
        if (from.getId().equals(to.getId())) {
            throw new IllegalArgumentException("Исходная и целевая ячейки совпадают");
        }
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
