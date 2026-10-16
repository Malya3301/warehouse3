package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class StockService {

    private final StockRepository stockRepository;
    private final OperationRepository operationRepository;
    private final MovementRepository movementRepository;
    private final LocationRepository locationRepository;

    @Transactional
    public void receiveStock(Variant variant, Location location, int qty, AppUser user, String comment) {
        if (qty <= 0) throw new IllegalArgumentException("Количество должно быть больше 0");

        Operation operation = new Operation();
        operation.setType("RECEIPT");
        operation.setCreatedAt(Instant.now());
        operation.setUser(user);
        operation.setComment(comment);
        operationRepository.save(operation);

        Movement movement = new Movement();
        movement.setOperation(operation);
        movement.setVariant(variant);
        movement.setLocation(location);
        movement.setDelta(qty);
        movementRepository.save(movement);

        Stock stock = stockRepository.findByVariantIdAndLocationId(variant.getId(), location.getId())
                .orElseGet(() -> {
                    Stock newStock = new Stock();
                    newStock.setVariant(variant);
                    newStock.setLocation(location);
                    newStock.setQty(0);
                    return newStock;
                });

        stock.setQty(stock.getQty() + qty);
        stockRepository.save(stock);
    }

    // Найти рекомендуемую ячейку: где уже лежит эта модель
    public Optional<Location> findRecommendedCell(FrameModel model, Long excludeLocationId) {
        // Ищем все ячейки, где есть остатки этой модели (любого цвета/размера)
        List<Stock> stocks = stockRepository.findAllWithPositiveQty();

        return stocks.stream()
                .filter(s -> s.getVariant().getFrameModel().getId().equals(model.getId()))
                .filter(s -> !s.getLocation().getId().equals(excludeLocationId))
                .findFirst()
                .map(Stock::getLocation);
    }

    // Получить все ячейки склада для выбора
    public List<Location> getAllCells(Long warehouseId) {
        return locationRepository.findByWarehouseIdAndTypeAndArchivedFalse(warehouseId, "SHELF");
    }
}