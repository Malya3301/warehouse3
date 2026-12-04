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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.view.RedirectView;

@Controller
@RequiredArgsConstructor
public class StockMovementReportController {
    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");

    private final StockMovementReport report;

    @GetMapping("/reports/stock-movements.{format:xlsx|csv}")
    public Object download(@PathVariable String format, @RequestParam(required = false) String from,
                           @RequestParam(required = false) String to,
                           RedirectAttributes redirect) {
        try {
            var period = StockMovementReport.Period.parse(from, to);
            boolean csv = "csv".equals(format);
            byte[] document = csv ? report.createCsv(period) : report.create(period);
            String filename = "stock-movements-" + period.from() + "_" + period.to() + "." + format;
            return ResponseEntity.ok()
                    .contentType(csv ? CSV : XLSX)
                    .cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename(filename).build().toString())
                    .body(document);
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("reportError", e.getMessage());
            redirect.addFlashAttribute("reportFrom", from);
            redirect.addFlashAttribute("reportTo", to);
            return new RedirectView("/stock/overview#movement-report", true);
        }
    }
}
