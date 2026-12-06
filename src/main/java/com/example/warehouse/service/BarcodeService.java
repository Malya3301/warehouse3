package com.example.warehouse.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.oned.Code128Writer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/**
 * Генерация штрихкодов Code 128 на лету (ZXing).
 *
 * Картинки НЕ хранятся в БД (см. AGENTS.md): они однозначно вычисляются из кода,
 * кеширование выполняется на уровне HTTP (Cache-Control/ETag) и в браузере.
 */
@Service
@Slf4j
public class BarcodeService {

    /** Ширина одного модуля в пикселях по умолчанию (для 203 dpi принтера). */
    public static final int DEFAULT_MODULE_WIDTH = 2;
    /** Высота штрихов в пикселях по умолчанию. */
    public static final int DEFAULT_BAR_HEIGHT = 60;
    /** Тихие поля, которые генератор добавляет к штрихам. */
    public static final int DEFAULT_MARGIN = 4;

    private static final int MAX_MODULE_WIDTH = 8;
    private static final int MAX_BAR_HEIGHT = 400;
    private static final int MAX_MARGIN = 64;

    public record BarcodeImage(byte[] bytes, String contentType, int width, int height) {
    }

    public record LabelBarcode(int moduleWidth, double widthMm) { }

    public LabelBarcode labelBarcode(String code) {
        double mmPerDot = 25.4 / 203;
        // 30 мм бумаги минус поля по 0,8 мм. Предпочитаем два целых пикселя на модуль.
        int width = pngWidthPixels(code, 2, DEFAULT_MARGIN);
        if (width * mmPerDot <= 28.4) return new LabelBarcode(2, width * mmPerDot);
        return new LabelBarcode(1, pngWidthPixels(code, 1, DEFAULT_MARGIN) * mmPerDot);
    }

    /** Кодирует строку в Code 128. Бросает IllegalArgumentException для пустого/непригодного кода. */
    public BitMatrix encodeCode128(String code, int margin) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Пустой код штрихкода");
        }
        String normalized = code.trim();
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, Math.min(MAX_MARGIN, Math.max(0, margin)));
        return new Code128Writer().encode(normalized, BarcodeFormat.CODE_128, 0, 0, hints);
    }

    /** PNG-картинка: чёрные штрихи на белом фоне, без человекочитаемой подписи. */
    public BarcodeImage toPng(String code, int moduleWidth, int barHeight, int margin) {
        int mw = clamp(moduleWidth, 1, MAX_MODULE_WIDTH, DEFAULT_MODULE_WIDTH);
        int bh = clamp(barHeight, 10, MAX_BAR_HEIGHT, DEFAULT_BAR_HEIGHT);

        BitMatrix matrix = encodeCode128(code, margin);
        int width = matrix.getWidth() * mw;
        int height = bh;

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY);
        var g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.BLACK);
        for (int x = 0; x < matrix.getWidth(); x++) {
            for (int y = 0; y < matrix.getHeight(); y++) {
                if (matrix.get(x, y)) {
                    g.fillRect(x * mw, 0, mw, height);
                    break; // штрих на всю высоту — дальше идти смысла нет
                }
            }
        }
        g.dispose();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream(2048)) {
            ImageIO.write(image, "png", out);
            return new BarcodeImage(out.toByteArray(), "image/png", width, height);
        } catch (IOException e) {
            throw new IllegalStateException("Ошибка генерации PNG штрихкода", e);
        }
    }

    /** Exact PNG pixel width for the same normalized parameters used by {@link #toPng}. */
    public int pngWidthPixels(String code, int moduleWidth, int margin) {
        int mw = clamp(moduleWidth, 1, MAX_MODULE_WIDTH, DEFAULT_MODULE_WIDTH);
        int quietZone = margin > 0 ? margin : DEFAULT_MARGIN;
        return encodeCode128(code, quietZone).getWidth() * mw;
    }

    /** SVG-картинка: масштабируется без потерь, удобна для печати. */
    public BarcodeImage toSvg(String code, int moduleWidth, int barHeight, int margin) {
        int mw = clamp(moduleWidth, 1, MAX_MODULE_WIDTH, DEFAULT_MODULE_WIDTH);
        int bh = clamp(barHeight, 10, MAX_BAR_HEIGHT, DEFAULT_BAR_HEIGHT);

        BitMatrix matrix = encodeCode128(code, margin);
        int width = matrix.getWidth() * mw;
        int height = bh;

        StringBuilder sb = new StringBuilder(width * 4);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(width)
          .append("\" height=\"").append(height)
          .append("\" viewBox=\"0 0 ").append(width).append(' ').append(height).append("\">\n");
        sb.append("<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>\n");
        sb.append("<g fill=\"#000000\" shape-rendering=\"crispEdges\">\n");

        // Сливаем подряд идущие чёрные модули в один <rect> — файл получается в разы короче.
        int runStart = -1;
        for (int x = 0; x <= matrix.getWidth(); x++) {
            boolean black = x < matrix.getWidth() && matrix.get(x, 0);
            if (black && runStart < 0) {
                runStart = x;
            } else if (!black && runStart >= 0) {
                sb.append("<rect x=\"").append(runStart * mw)
                  .append("\" y=\"0\" width=\"").append((x - runStart) * mw)
                  .append("\" height=\"").append(height).append("\"/>\n");
                runStart = -1;
            }
        }
        sb.append("</g>\n</svg>\n");

        return new BarcodeImage(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8), "image/svg+xml", width, height);
    }

    /**
     * Стабильный ETag для набора параметров. Код варианта неизменен,
     * поэтому кеш можно держать «навсегда».
     */
    public String etag(String code, String format, int moduleWidth, int barHeight, int margin) {
        String raw = code + '|' + format + '|' + moduleWidth + '|' + barHeight + '|' + margin;
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(40);
            for (int i = 0; i < 16; i++) {
                hex.append(Character.forDigit((digest[i] >> 4) & 0xF, 16));
                hex.append(Character.forDigit(digest[i] & 0xF, 16));
            }
            return '"' + hex.toString() + '"';
        } catch (java.security.NoSuchAlgorithmException e) {
            return '"' + Integer.toHexString(raw.hashCode()) + '"';
        }
    }

    private int clamp(int value, int min, int max, int fallback) {
        if (value <= 0) {
            return fallback;
        }
        return Math.min(Math.max(value, min), max);
    }
}
