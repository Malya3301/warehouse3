package com.example.warehouse.web;

import com.example.warehouse.service.BackupControl;
import com.example.warehouse.web.dto.Breadcrumb;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/admin/backups")
@RequiredArgsConstructor
public class BackupController {
    private final BackupControl backupControl;

    @GetMapping
    public String page(ModelMap model) {
        model.addAttribute("backup", backupControl.status());
        model.addAttribute("canDownload", backupControl.downloadableCopy().isPresent());
        model.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("Резервные копии")));
        return "admin/backups";
    }

    @GetMapping("/download")
    public ResponseEntity<FileSystemResource> download() {
        return backupControl.downloadableCopy()
                .map(file -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                ContentDisposition.attachment().filename(file.getFileName().toString()).build().toString())
                        .body(new FileSystemResource(file)))
                .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build());
    }

    @PostMapping
    public String request(RedirectAttributes redirect) {
        switch (backupControl.request()) {
            case ENQUEUED -> redirect.addFlashAttribute("success", "Запрос принят. Копия появится после завершения.");
            case ALREADY_PENDING -> redirect.addFlashAttribute("warning", "Резервное копирование уже запрошено или идёт.");
            case UNAVAILABLE -> redirect.addFlashAttribute("error", "Сервис бэкапов недоступен. Проверьте контейнер backup.");
        }
        return "redirect:/admin/backups";
    }
}
