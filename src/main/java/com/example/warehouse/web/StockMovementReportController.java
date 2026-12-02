package com.example.warehouse.web;

import com.example.warehouse.service.StockMovementReport;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.view.RedirectView;

@Controller
@RequiredArgsConstructor
public class StockMovementReportController {
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final StockMovementReport report;

    @GetMapping("/reports/stock-movements.xlsx")
    public Object download(@RequestParam(required = false) String from,
                           @RequestParam(required = false) String to,
                           RedirectAttributes redirect) {
        try {
            var period = StockMovementReport.Period.parse(from, to);
            byte[] workbook = report.create(period);
            String filename = "stock-movements-" + period.from() + "_" + period.to() + ".xlsx";
            return ResponseEntity.ok()
                    .contentType(XLSX)
                    .cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename(filename).build().toString())
                    .body(workbook);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("reportError", e.getMessage());
            redirect.addFlashAttribute("reportFrom", from);
            redirect.addFlashAttribute("reportTo", to);
            return new RedirectView("/stock/overview#movement-report", true);
        }
    }
}
