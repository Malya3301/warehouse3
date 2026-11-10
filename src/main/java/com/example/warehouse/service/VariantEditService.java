package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Правка атрибутов вариантов без изменения штрихкода, остатков и движений. */
@Service
@RequiredArgsConstructor
public class VariantEditService {

    public static final String FIELD_MODEL = "MODEL";
    public static final String FIELD_COLORS = "COLORS";
    public static final String FIELD_SIZE = "SIZE";
    public static final String FIELD_ARCHIVED = "ARCHIVED";

    private final VariantRepository variantRepository;
    private final VariantColorRepository variantColorRepository;
    private final StockRepository stockRepository;
    private final VariantChangeRepository changeRepository;
    private final InventoryCellRepository inventoryCellRepository;

    public record UpdateRequest(FrameModel model, List<VariantService.ColorChoice> colors,
                                int sizeLens, int sizeBridge, int sizeTemple, String reason) {}

    public record PreviewRow(String field, String oldValue, String newValue) {}

    public record Preview(List<PreviewRow> rows, Variant duplicate, List<String> cellConflicts,
                          List<String> inventoryWarnings) {}

    public record UpdateResult(Variant variant, Variant duplicate, List<String> cellConflicts,
                               List<String> inventoryWarnings) {}

    @Transactional
    public Preview preview(Variant variant, UpdateRequest request, AppUser user) {
        requireManager(user);
        requireValid(variant, request);
        List<PreviewRow> rows = new ArrayList<>();
        if (!variant.getFrameModel().getId().equals(request.model().getId())) {
            rows.add(new PreviewRow("Модель", label(variant.getFrameModel()), label(request.model())));
        }
        String oldColors = variant.getColorsLabel();
        String newColors = colorsLabel(request.colors());
        if (!oldColors.equals(newColors)) {
            rows.add(new PreviewRow("Цвет", oldColors, newColors));
        }
        if (isSizeChanged(variant, request)) {
            rows.add(new PreviewRow("Размер", sizeLabel(variant), sizeLabel(request)));
        }
        return new Preview(rows, findDuplicate(variant, request), findCellConflicts(variant, request),
                inventoryWarnings(variant));
    }

    @Transactional
    public UpdateResult apply(Variant variant, UpdateRequest request, AppUser user, String batchId) {
        Preview preview = preview(variant, request, user);
        if (!preview.cellConflicts().isEmpty()) {
            throw new IllegalStateException(String.join(" ", preview.cellConflicts()));
        }
        if (preview.duplicate() != null) {
            throw new IllegalStateException(duplicateMessage(preview.duplicate()));
        }

        String barcode = variant.getBarcode();
        if (!variant.getFrameModel().getId().equals(request.model().getId())) {
            log(variant, user, FIELD_MODEL, label(variant.getFrameModel()), label(request.model()), batchId, request.reason());
            variant.setFrameModel(request.model());
        }
        if (!variant.getColorsLabel().equals(colorsLabel(request.colors()))) {
            log(variant, user, FIELD_COLORS, variant.getColorsLabel(), colorsLabel(request.colors()), batchId, request.reason());
            replaceColors(variant, request.colors());
        }
        if (isSizeChanged(variant, request)) {
            log(variant, user, FIELD_SIZE, sizeLabel(variant), sizeLabel(request), batchId, request.reason());
            variant.setSizeLens(request.sizeLens());
            variant.setSizeBridge(request.sizeBridge());
            variant.setSizeTemple(request.sizeTemple());
        }
        variantRepository.saveAndFlush(variant);
        if (!barcode.equals(variant.getBarcode())) {
            throw new IllegalStateException("Штрихкод изменился — операция остановлена");
        }
        return new UpdateResult(variant, null, List.of(), preview.inventoryWarnings());
    }

    private void requireManager(AppUser user) {
        if (user == null || !("ADMIN".equals(user.getRole()) || "MANAGER".equals(user.getRole()))) {
            throw new IllegalStateException("Недостаточно прав для правки варианта");
        }
    }

    private void requireValid(Variant variant, UpdateRequest request) {
        if (variant == null || request == null || request.model() == null) {
            throw new IllegalArgumentException("Заполните модель варианта");
        }
        if (request.colors() == null || request.colors().isEmpty()) {
            throw new IllegalArgumentException("Добавьте хотя бы один цвет");
        }
        for (VariantService.ColorChoice choice : request.colors()) {
            if (choice.color() == null || choice.color().getId() == null
                    || choice.finish() == null || choice.finish().getId() == null) {
                throw new IllegalArgumentException("Выберите цвет и тип отделки");
            }
        }
        VariantService.canonicalColorsKey(request.colors());
        VariantService.validateSize(request.sizeLens(), request.sizeBridge(), request.sizeTemple());
    }

    private Variant findDuplicate(Variant variant, UpdateRequest request) {
        String key = VariantService.canonicalColorsKey(request.colors());
        return variantRepository.findByFrameModelAndColorsKeyAndSizeLensAndSizeBridgeAndSizeTemple(
                        request.model(), key, request.sizeLens(), request.sizeBridge(), request.sizeTemple())
                .filter(other -> !other.getId().equals(variant.getId()))
                .orElse(null);
    }

    private List<String> findCellConflicts(Variant variant, UpdateRequest request) {
        if (variant.getFrameModel().getId().equals(request.model().getId())) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (Stock stock : stockRepository.findByVariantId(variant.getId())) {
            if (stock.getQty() <= 0 || !"SHELF".equals(stock.getLocation().getType())) continue;
            for (Stock neighbour : stockRepository.findPositiveByLocationId(stock.getLocation().getId())) {
                if (neighbour.getVariant().getId().equals(variant.getId())) continue;
                if (!neighbour.getVariant().getFrameModel().getId().equals(request.model().getId())) {
                    result.add("Ячейка " + stock.getLocation().getCode() + ": рядом лежит "
                            + label(neighbour.getVariant().getFrameModel()) + " "
                            + neighbour.getVariant().getColorsLabel());
                }
            }
        }
        return result;
    }

    /** Мягкое предупреждение: ячейки с остатком варианта участвуют в активной инвентаризации. */
    private List<String> inventoryWarnings(Variant variant) {
        List<Long> locationIds = stockRepository.findByVariantId(variant.getId()).stream()
                .filter(stock -> stock.getQty() > 0)
                .filter(stock -> "SHELF".equals(stock.getLocation().getType()))
                .map(stock -> stock.getLocation().getId())
                .distinct().sorted().toList();
        if (locationIds.isEmpty()) return List.of();
        List<String> result = new ArrayList<>();
        for (InventoryCell cell : inventoryCellRepository.findActiveForLocations(locationIds)) {
            Inventory inventory = cell.getInventory();
            result.add("Ячейка " + cell.getLocation().getCode() + " сейчас в инвентаризации №" + inventory.getNumber()
                    + ". Правка не меняет остаток, но ячейку нужно будет пересчитать.");
        }
        return result;
    }

    private void replaceColors(Variant variant, List<VariantService.ColorChoice> choices) {
        for (VariantColor old : List.copyOf(variant.getVariantColors())) {
            variant.getVariantColors().remove(old);
            variantColorRepository.delete(old);
        }
        variantColorRepository.flush();
        int position = 0;
        for (VariantService.ColorChoice choice : choices) {
            VariantColor vc = new VariantColor();
            vc.setVariant(variant);
            vc.setColor(choice.color());
            vc.setFinish(choice.finish());
            vc.setPosition(position++);
            variant.addVariantColor(vc);
        }
        variant.setColor(choices.get(0).color());
        variant.setColorsKey(VariantService.canonicalColorsKey(choices));
    }

    private static boolean isSizeChanged(Variant variant, UpdateRequest request) {
        return variant.getSizeLens() != request.sizeLens()
                || variant.getSizeBridge() != request.sizeBridge()
                || variant.getSizeTemple() != request.sizeTemple();
    }

    private void log(Variant variant, AppUser user, String field, String old, String newv, String batchId, String reason) {
        VariantChange change = new VariantChange();
        change.setVariant(variant);
        change.setUser(user);
        change.setField(field);
        change.setOldValue(old);
        change.setNewValue(newv);
        change.setBatchId(batchId);
        change.setReason(clean(reason));
        changeRepository.save(change);
    }

    private static String label(FrameModel model) {
        return model.getBrand().getName() + " " + model.getCode();
    }

    private static String colorsLabel(List<VariantService.ColorChoice> choices) {
        return choices.stream().map(choice -> {
            String name = choice.color().getName();
            return choice.finish().isDefaultFinish() ? name : name + " " + choice.finish().getName().toLowerCase(java.util.Locale.forLanguageTag("ru"));
        }).reduce((a, b) -> a + ", " + b).orElse("");
    }

    private static String sizeLabel(int lens, int bridge, int temple) {
        return lens == 0 && bridge == 0 && temple == 0 ? "Без размера" : lens + "-" + bridge + "-" + temple;
    }

    private static String sizeLabel(Variant variant) {
        return sizeLabel(variant.getSizeLens(), variant.getSizeBridge(), variant.getSizeTemple());
    }

    private static String sizeLabel(UpdateRequest request) {
        return sizeLabel(request.sizeLens(), request.sizeBridge(), request.sizeTemple());
    }

    private static String duplicateMessage(Variant duplicate) {
        return "Такой вариант уже есть (" + label(duplicate.getFrameModel()) + " "
                + duplicate.getColorsLabel() + " " + sizeLabel(duplicate) + ", штрихкод "
                + duplicate.getBarcode() + "). Объедините эти два варианта вместо дубля.";
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
