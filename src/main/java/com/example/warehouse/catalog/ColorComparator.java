package com.example.warehouse.catalog;

import java.util.Comparator;

/** Единый порядок цветов каталога и выбора в приёмке. */
public final class ColorComparator implements Comparator<Color> {
    public static final ColorComparator INSTANCE = new ColorComparator();
    private ColorComparator() { }

    @Override public int compare(Color a, Color b) {
        int c = Integer.compare(a.getColorGroup().ordinal(), b.getColorGroup().ordinal());
        if (c != 0) return c;
        Integer ao = a.getSortOrder(), bo = b.getSortOrder();
        if (ao != null || bo != null) {
            if (ao == null) return 1;
            if (bo == null) return -1;
            c = Integer.compare(ao, bo);
            if (c != 0) return c;
        }
        if (a.getColorGroup() == ColorGroup.REGULAR) {
            Hsl ah = hsl(a.getHex()), bh = hsl(b.getHex());
            boolean an = ah.s < .12, bn = bh.s < .12;
            if (an != bn) return an ? -1 : 1;
            c = an ? Double.compare(ah.l, bh.l) : Double.compare(ah.h, bh.h);
            if (c != 0) return c;
        }
        return a.getName().compareToIgnoreCase(b.getName());
    }

    private static Hsl hsl(String hex) {
        try {
            int rgb = Integer.parseInt(hex.substring(1), 16);
            double r = ((rgb >> 16) & 255) / 255d, g = ((rgb >> 8) & 255) / 255d, b = (rgb & 255) / 255d;
            double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
            double h = 0;
            if (delta != 0) {
                if (max == r) h = ((g - b) / delta) % 6;
                else if (max == g) h = (b - r) / delta + 2;
                else h = (r - g) / delta + 4;
                h = (h * 60 + 360) % 360;
            }
            double l = (max + min) / 2;
            double s = delta == 0 ? 0 : delta / (1 - Math.abs(2 * l - 1));
            return new Hsl(h, s, l);
        } catch (RuntimeException e) { return new Hsl(0, 0, .5); }
    }
    private record Hsl(double h, double s, double l) { }
}
