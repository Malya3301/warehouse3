package com.example.warehouse.service;

import com.example.warehouse.catalog.*;
import com.example.warehouse.catalog.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class VariantServiceTest {

    @Autowired
    private VariantService variantService;

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private ColorRepository colorRepository;

    @Autowired
    private FrameModelRepository frameModelRepository;

    @Autowired
    private VariantRepository variantRepository;

    @Autowired
    private ColorFinishRepository colorFinishRepository;

    private Brand brand;
    private FrameModel model;
    private Color color;

    @BeforeEach
    void setUp() {
        brand = new Brand();
        brand.setName("Brand-" + UUID.randomUUID());
        brand = brandRepository.save(brand);

        model = new FrameModel();
        model.setBrand(brand);
        model.setCode("MOD-" + UUID.randomUUID().toString().substring(0, 5));
        model = frameModelRepository.save(model);

        color = new Color();
        color.setName("Color-" + UUID.randomUUID().toString().substring(0, 5));
        color.setCode("C-" + UUID.randomUUID().toString().substring(0, 5));
        color = colorRepository.save(color);
    }

    @Test
    void createVariantSuccess() {
        var req = new VariantService.CreateRequest(model, color, 52, 18, 140);
        var res = variantService.findOrCreate(req);

        assertEquals(VariantService.Outcome.CREATED, res.outcome());
        assertNotNull(res.variant().getId());
        assertNotNull(res.variant().getBarcode());
        assertTrue(res.variant().getBarcode().startsWith("1"),
                "Штрихкод варианта должен начинаться с 1 (Code 128)");
        assertFalse(res.variant().isArchived());
    }

    @Test
    void findOrCreateWithMultipleColorsIsIdempotentRegardlessOfDisplayOrder() {
        Color second = new Color();
        second.setName("Second-" + UUID.randomUUID());
        second.setCode("S-" + UUID.randomUUID());
        second = colorRepository.save(second);
        ColorFinish glossy = colorFinishRepository.findFirstByDefaultFinishTrueAndActiveTrue().orElseThrow();
        var first = variantService.findOrCreate(model, List.of(
                new VariantService.ColorChoice(color, glossy, 0),
                new VariantService.ColorChoice(second, glossy, 1)), 52, 18, 140);
        var found = variantService.findOrCreate(model, List.of(
                new VariantService.ColorChoice(second, glossy, 0),
                new VariantService.ColorChoice(color, glossy, 1)), 52, 18, 140);
        assertEquals(VariantService.Outcome.CREATED, first.outcome());
        assertEquals(VariantService.Outcome.EXISTS, found.outcome());
        assertEquals(first.variant().getId(), found.variant().getId());
        assertEquals(2, first.variant().getVariantColors().size());
        assertEquals(first.variant().getBarcode(), found.variant().getBarcode());
    }

    @Test
    void duplicateVariantReturnsExistingWithoutCreatingSecond() {
        var req = new VariantService.CreateRequest(model, color, 52, 18, 140);
        var first = variantService.findOrCreate(req);
        assertEquals(VariantService.Outcome.CREATED, first.outcome());

        var second = variantService.findOrCreate(req);
        assertEquals(VariantService.Outcome.EXISTS, second.outcome());
        assertEquals(first.variant().getId(), second.variant().getId());
        assertEquals(first.variant().getBarcode(), second.variant().getBarcode());
    }

    @Test
    void archivedVariantIsRestored() {
        var req = new VariantService.CreateRequest(model, color, 54, 18, 140);
        var first = variantService.findOrCreate(req);
        first.variant().setArchived(true);
        variantRepository.save(first.variant());

        var second = variantService.findOrCreate(req);
        assertEquals(VariantService.Outcome.RESTORED, second.outcome());
        assertEquals(first.variant().getId(), second.variant().getId());
        assertFalse(second.variant().isArchived());
    }

    @Test
    void invalidSizeRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                variantService.findOrCreate(new VariantService.CreateRequest(model, color, 20, 18, 140)));

        assertThrows(IllegalArgumentException.class, () ->
                variantService.findOrCreate(new VariantService.CreateRequest(model, color, 52, 5, 140)));

        assertThrows(IllegalArgumentException.class, () ->
                variantService.findOrCreate(new VariantService.CreateRequest(model, color, 52, 18, 200)));
    }

    @Test
    void zeroSizesAllowedForMultiSizeLikeInReceive() {
        var req = new VariantService.CreateRequest(model, color, 0, 0, 0);
        var res = variantService.findOrCreate(req);
        assertEquals(VariantService.Outcome.CREATED, res.outcome());
    }

    @Test
    void multipleSizesCreatedInBatch() {
        List<int[]> sizes = List.of(
                new int[]{50, 18, 140},
                new int[]{52, 18, 140},
                new int[]{54, 18, 140}
        );
        List<VariantService.CreateResult> results = variantService.findOrCreateAll(model, color, sizes);
        assertEquals(3, results.size());
        for (var r : results) {
            assertEquals(VariantService.Outcome.CREATED, r.outcome());
            assertNotNull(r.variant().getBarcode());
        }
        long uniqueBarcodes = results.stream().map(r -> r.variant().getBarcode()).distinct().count();
        assertEquals(3, uniqueBarcodes);
    }

    @Test
    void saveModelDuplicateCodePerBrandRejected() {
        variantService.saveModel(brand.getId(), null, "M-DUP", null, null, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                variantService.saveModel(brand.getId(), null, "m-dup", null, null, null));
        assertTrue(ex.getMessage().contains("уже есть у бренда"));
    }

    @Test
    void saveModelStoresCostWithKopecks() {
        FrameModel saved = variantService.saveModel(
                brand.getId(), null, "M-COST", null, null, null, false, new BigDecimal("1250.50"));

        assertEquals(new BigDecimal("1250.50"), saved.getCost());
    }

    @Test
    void saveModelRejectsNegativeCost() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                variantService.saveModel(
                        brand.getId(), null, "M-NEG", null, null, null, false, new BigDecimal("-0.01")));

        assertEquals("Стоимость модели не может быть отрицательной", ex.getMessage());
    }
}
