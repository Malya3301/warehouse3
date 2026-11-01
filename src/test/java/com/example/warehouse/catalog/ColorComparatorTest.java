package com.example.warehouse.catalog;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ColorComparatorTest {
    @Test void neutralsPrecedeChromaticAndMetalsComeAfterRegulars() {
        Color red = color("Красный", "#FF0000", ColorGroup.REGULAR);
        Color white = color("Белый", "#FFFFFF", ColorGroup.REGULAR);
        Color silver = color("Серебряный", "#C0C0C0", ColorGroup.METAL);
        List<Color> colors = List.of(silver, red, white);
        assertEquals(List.of(white, red, silver), colors.stream().sorted(ColorComparator.INSTANCE).toList());
    }
    @Test void explicitOrderTakesPriorityWithinGroup() {
        Color red = color("Красный", "#FF0000", ColorGroup.REGULAR);
        Color black = color("Чёрный", "#000000", ColorGroup.REGULAR);
        red.setSortOrder(-1);
        assertEquals(List.of(red, black), List.of(black, red).stream().sorted(ColorComparator.INSTANCE).toList());
    }
    private Color color(String name, String hex, ColorGroup group) {
        Color color = new Color(); color.setName(name); color.setHex(hex); color.setColorGroup(group); return color;
    }
}
