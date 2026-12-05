package com.example.warehouse.web;

import com.example.warehouse.service.DictionaryExport;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/dictionaries")
public class DictionaryExportController {
    private final DictionaryExport export;

    @GetMapping("/{type}/export.{format:csv|xlsx}")
    public ResponseEntity<byte[]> dictionary(@PathVariable String type, @PathVariable String format) {
        return download(type, null, format);
    }

    @GetMapping("/brands/{id}/models/export.{format:csv|xlsx}")
    public ResponseEntity<byte[]> models(@PathVariable Long id, @PathVariable String format) {
        return download("models", id, format);
    }

    @GetMapping("/models/{id}/variants/export.{format:csv|xlsx}")
    public ResponseEntity<byte[]> variants(@PathVariable Long id, @PathVariable String format) {
        return download("variants", id, format);
    }

    private ResponseEntity<byte[]> download(String type, Long id, String format) {
        boolean csv = "csv".equals(format);
        String filename = type + (id == null ? "" : "-" + id) + "." + format;
        return export.create(type, id, csv).map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(csv ? "text/csv;charset=UTF-8"
                                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                        .cacheControl(CacheControl.noStore())
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(filename).build().toString())
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
