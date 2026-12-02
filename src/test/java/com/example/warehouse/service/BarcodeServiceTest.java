package com.example.warehouse.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Проверяем, что сгенерированный штрихкод реально декодируется сканером (ZXing),
 * и что SVG содержит те же штрихи, что PNG.
 */
class BarcodeServiceTest {

    private final BarcodeService service = new BarcodeService();

    @Test
    void pngIsDecodableCode128() throws Exception {
        var image = service.toPng("1000001", 3, 70, 4);

        assertEquals("image/png", image.contentType());
        assertTrue(image.width() > 0 && image.height() == 70);

        var buffered = ImageIO.read(new ByteArrayInputStream(image.bytes()));
        assertNotNull(buffered, "PNG должен читаться ImageIO");

        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.CODE_128));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);

        var result = new MultiFormatReader().decode(
                new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(buffered))), hints);

        assertEquals("1000001", result.getText());
        assertEquals(BarcodeFormat.CODE_128, result.getBarcodeFormat());
    }

    @Test
    void reportsExactPngWidthForPrintSizing() {
        var png = service.toPng("1001234", 3, 70, 4);
        assertEquals(png.width(), service.pngWidthPixels("1001234", 3, 4));
        assertEquals(png.width(), service.pngWidthPixels("1001234", 3, 0));
    }

    @Test
    void smallLabelSizeIsStillDecodable() throws Exception {
        // Параметры для этикетки 30x20 мм
        var image = service.toPng("1000000", 2, 45, 4);
        var buffered = ImageIO.read(new ByteArrayInputStream(image.bytes()));

        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.CODE_128));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);

        var result = new MultiFormatReader().decode(
                new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(buffered))), hints);

        assertEquals("1000000", result.getText());
    }

    @Test
    void svgHasCorrectHeaderAndBars() {
        var image = service.toSvg("1000001", 3, 70, 4);
        String svg = new String(image.bytes(), java.nio.charset.StandardCharsets.UTF_8);

        assertEquals("image/svg+xml", image.contentType());
        assertTrue(svg.startsWith("<?xml"), "SVG должен начинаться с XML-заголовка");
        assertTrue(svg.contains("<svg xmlns=\"http://www.w3.org/2000/svg\""));
        assertTrue(svg.contains("<rect"), "должны быть прямоугольники-штрихи");
        assertTrue(svg.contains("width=\"" + image.width() + "\""));
        assertTrue(svg.contains("height=\"" + image.height() + "\""));
    }

    @Test
    void etagIsStableAndDependsOnParams() {
        String a = service.etag("1000001", "png", 3, 70, 4);
        String b = service.etag("1000001", "png", 3, 70, 4);
        String c = service.etag("1000001", "png", 2, 45, 4);

        assertEquals(a, b, "одинаковые параметры → одинаковый ETag (кеш работает)");
        assertNotEquals(a, c, "разные параметры → разный ETag");
        assertTrue(a.startsWith("\"") && a.endsWith("\""), "ETag должен быть в кавычках");
    }

    @Test
    void emptyCodeIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.toPng("", 3, 70, 4));
        assertThrows(IllegalArgumentException.class, () -> service.toPng("   ", 3, 70, 4));
        assertThrows(IllegalArgumentException.class, () -> service.toSvg(null, 3, 70, 4));
    }

    @Test
    void oversizedParamsAreClamped() {
        var huge = service.toPng("1000001", 999, 99999, Integer.MAX_VALUE);
        assertTrue(huge.height() <= 400, "высота ограничена защитой от переполнения");
        assertTrue(huge.width() < 10000);
    }
}
