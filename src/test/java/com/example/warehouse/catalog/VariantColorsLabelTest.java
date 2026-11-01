package com.example.warehouse.catalog;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class VariantColorsLabelTest {
    @Test void labelsSkipDefaultFinishAndAvoidTransparentDuplicate() {
        Variant v = new Variant();
        Color black = color("Чёрный", null, ColorGroup.REGULAR);
        Color silver = color("Серебряный", "Серебро", ColorGroup.METAL);
        Color transparent = color("Прозрачный", null, ColorGroup.TRANSPARENT);
        ColorFinish glossy = finish("Глянцевый", true), matte = finish("Матовый", false), clear = finish("Прозрачный", false);
        v.addVariantColor(pair(black, clear, 0));
        v.addVariantColor(pair(silver, glossy, 1));
        assertEquals("Чёрный прозрачный, Серебряный", v.getColorsLabel());
        assertEquals("Чёрный прозрачный + Серебряный", v.getColorsLabelForInterface());
        assertEquals("Серый матовый", single("Серый", ColorGroup.REGULAR, matte).getColorsLabel());
        assertEquals("Чёрный", single("Чёрный", ColorGroup.REGULAR, glossy).getColorsLabel());
        assertEquals("Стекло", single("Прозрачный", ColorGroup.TRANSPARENT, clear, "Стекло").getColorsLabelShort());
        assertEquals("Прозрачный", single("Прозрачный", ColorGroup.TRANSPARENT, clear).getColorsLabel());
    }
    private Variant single(String name, ColorGroup group, ColorFinish finish) { return single(name, group, finish, null); }
    private Variant single(String name, ColorGroup group, ColorFinish finish, String shortName) {
        Variant v = new Variant(); Color c = color(name, shortName, group); v.addVariantColor(pair(c, finish, 0)); return v;
    }
    private Color color(String name, String shortName, ColorGroup group) {
        Color c = new Color(); c.setName(name); c.setShortName(shortName); c.setColorGroup(group); return c;
    }
    private ColorFinish finish(String name, boolean isDefault) {
        ColorFinish f = new ColorFinish(); f.setName(name); f.setDefaultFinish(isDefault); return f;
    }
    private VariantColor pair(Color color, ColorFinish finish, int position) {
        VariantColor vc = new VariantColor(); vc.setColor(color); vc.setFinish(finish); vc.setPosition(position); return vc;
    }
}
