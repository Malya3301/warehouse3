package com.example.warehouse.service;

import com.example.warehouse.catalog.Color;
import com.example.warehouse.catalog.ColorFinish;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;

class VariantColorsKeyTest {
    @Test void canonicalKeyDoesNotDependOnDisplayOrder() {
        Color black = color(5L); Color silver = color(2L);
        ColorFinish matte = finish(8L); ColorFinish glossy = finish(1L);
        String forward = VariantService.canonicalColorsKey(List.of(
                new VariantService.ColorChoice(black, matte, 0),
                new VariantService.ColorChoice(silver, glossy, 1)));
        String reversed = VariantService.canonicalColorsKey(List.of(
                new VariantService.ColorChoice(silver, glossy, 0),
                new VariantService.ColorChoice(black, matte, 1)));
        assertEquals("2:1,5:8", forward);
        assertEquals(forward, reversed);
    }
    private Color color(long id) { Color c = new Color(); c.setId(id); return c; }
    private ColorFinish finish(long id) { ColorFinish f = new ColorFinish(); f.setId(id); return f; }
}
