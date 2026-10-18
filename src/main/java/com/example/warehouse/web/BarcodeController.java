package com.example.warehouse.web;

import com.example.warehouse.service.BarcodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Duration;

/**
 * Штрихкод картинкой (Code 128). См. AGENTS.md:
 *  - картинка генерируется на лету, в БД не хранится;
 *  - отдаётся с долгим кешированием (Cache-Control + ETag), так как код неизменен;
 *  - должна открываться/сохраняться стандартными средствами браузера.
 */
@Controller
@RequiredArgsConstructor
@Slf4j
public class BarcodeController {

    private final BarcodeService barcodeService;

    @GetMapping("/barcode/{code}.png")
    public ResponseEntity<byte[]> png(@PathVariable String code,
                                      @RequestParam(defaultValue = "0") int w,
                                      @RequestParam(defaultValue = "0") int h,
                                      @RequestParam(defaultValue = "0") int margin,
                                      @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        return render(code, "png", w, h, margin, ifNoneMatch);
    }

    @GetMapping("/barcode/{code}.svg")
    public ResponseEntity<byte[]> svg(@PathVariable String code,
                                      @RequestParam(defaultValue = "0") int w,
                                      @RequestParam(defaultValue = "0") int h,
                                      @RequestParam(defaultValue = "0") int margin,
                                      @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        return render(code, "svg", w, h, margin, ifNoneMatch);
    }

    private ResponseEntity<byte[]> render(String code, String format, int w, int h, int margin, String ifNoneMatch) {
        int moduleWidth = w > 0 ? w : BarcodeService.DEFAULT_MODULE_WIDTH;
        int barHeight = h > 0 ? h : BarcodeService.DEFAULT_BAR_HEIGHT;
        int quietZone = margin > 0 ? margin : BarcodeService.DEFAULT_MARGIN;

        String etag = barcodeService.etag(code, format, moduleWidth, barHeight, quietZone);

        // Код варианта неизменен => содержимое картинки для тех же параметров всегда одинаково.
        CacheControl cache = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .eTag(etag)
                    .cacheControl(cache)
                    .build();
        }

        try {
            BarcodeService.BarcodeImage image = "svg".equals(format)
                    ? barcodeService.toSvg(code, moduleWidth, barHeight, quietZone)
                    : barcodeService.toPng(code, moduleWidth, barHeight, quietZone);

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(image.contentType()))
                    .eTag(etag)
                    .cacheControl(cache)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"barcode-" + sanitize(code) + "." + format + "\"")
                    .body(image.bytes());
        } catch (IllegalArgumentException e) {
            log.warn("Некорректный код штрихкода '{}': {}", code, e.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }

    private String sanitize(String code) {
        return code.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
