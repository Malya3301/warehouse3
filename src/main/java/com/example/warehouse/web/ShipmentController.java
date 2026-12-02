package com.example.warehouse.web;

import com.example.warehouse.catalog.AppUser;
import com.example.warehouse.catalog.Location;
import com.example.warehouse.catalog.Movement;
import com.example.warehouse.catalog.Operation;
import com.example.warehouse.catalog.Store;
import com.example.warehouse.catalog.Variant;
import com.example.warehouse.catalog.repository.AppUserRepository;
import com.example.warehouse.catalog.repository.LocationRepository;
import com.example.warehouse.catalog.repository.MovementRepository;
import com.example.warehouse.catalog.repository.OperationRepository;
import com.example.warehouse.catalog.repository.VariantRepository;
import com.example.warehouse.service.ScanService;
import com.example.warehouse.service.StockService;
import com.example.warehouse.service.StoreService;
import com.example.warehouse.web.dto.Breadcrumb;
import com.example.warehouse.web.dto.ShipmentForm;
import com.example.warehouse.web.dto.ShipmentRowDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ModelMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Выгрузка (шаг 7): страница сканирования, проведение одной операцией SHIPMENT
 * через StockService, отмена обратной операцией и история выгрузок.
 *
 * Остаток меняет ТОЛЬКО StockService (AGENTS.md): контроллер лишь собирает строки
 * из идентификаторов и передаёт их в shipStock — в одной транзакции.
 */
@Controller
@RequestMapping("/shipments")
@RequiredArgsConstructor
@Slf4j
public class ShipmentController {

    private final StockService stockService;
    private final VariantRepository variantRepository;
    private final LocationRepository locationRepository;
    private final OperationRepository operationRepository;
    private final MovementRepository movementRepository;
    private final AppUserRepository appUserRepository;
    private final StoreService storeService;

    /** Страница «Выгрузка»: поле сканера всегда в фокусе, строки собираются на клиенте. */
    @GetMapping("/new")
    public String newShipmentPage(ModelMap modelMap) {
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/shipments", "Выгрузки"),
                Breadcrumb.current("Новая выгрузка")));
        // После ошибки формы во flash лежит сохранённая форма — не затираем её пустой.
        if (!modelMap.containsAttribute("shipmentForm")) {
            modelMap.addAttribute("shipmentForm", new ShipmentForm());
        }
        ShipmentForm form = (ShipmentForm) modelMap.get("shipmentForm");
        if (isBlank(form.getRequestKey())) form.setRequestKey(UUID.randomUUID().toString());
        // Список «Кому»: активные магазины из справочника (необязательное поле).
        modelMap.addAttribute("stores", storeService.listActive(null));
        return "shipments/new";
    }

    /**
     * Проведение выгрузки: одна операция SHIPMENT + по движению на строку, всё в одной
     * транзакции (StockService.shipStock). Любая ошибка — откат целиком.
     */
    @PostMapping
    public String createShipment(@ModelAttribute("shipmentForm") ShipmentForm form,
                                 RedirectAttributes redirectAttributes) {
        UUID requestKey = null;
        Long userId = null;
        try {
            if (!isBlank(form.getRequestKey())) {
                try {
                    requestKey = UUID.fromString(form.getRequestKey());
                } catch (IllegalArgumentException ex) {
                    form.setRequestKey(null);
                    throw new IllegalArgumentException("Форма устарела. Проверьте позиции и подтвердите выгрузку ещё раз.");
                }
            }
            AppUser user = currentUser();
            userId = user.getId();
            String replay = shipmentReplay(userId, requestKey);
            if (replay != null) return replay;

            List<StockService.ShipmentLine> lines = new ArrayList<>();
            if (form.getLines() != null) {
                for (ShipmentForm.Line line : form.getLines()) {
                    if (isBlank(line.getVariantId()) || isBlank(line.getLocationId())) {
                        continue;
                    }
                    Long variantId = parseId(line.getVariantId());
                    Long locationId = parseId(line.getLocationId());
                    if (variantId == null || locationId == null) {
                        throw new IllegalArgumentException(
                                "Строка выгрузки повреждена: неверный номер товара или ячейки («" +
                                line.getVariantId() + "» / «" + line.getLocationId() + "»). " +
                                "Обновите страницу и отсканируйте товар заново.");
                    }
                    Variant variant = variantRepository.findById(variantId)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Вариант не найден (id " + variantId + "). Обновите страницу и отсканируйте товар заново."));
                    Location location = locationRepository.findById(locationId)
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Ячейка не найдена (id " + locationId + "). Обновите страницу и отсканируйте товар заново."));
                    lines.add(new StockService.ShipmentLine(variant, location, line.getQty()));
                }
            }
            if (lines.isEmpty()) {
                throw new IllegalArgumentException("Выгрузка пуста: отсканируйте хотя бы одну оправу");
            }

            // Магазин из справочника — необязателен; «Кому» свободным текстом сохраняется отдельно.
            Store store = null;
            Long storeId = parseId(form.getStoreId());
            if (storeId != null) {
                store = storeService.requireActive(storeId);
            }
            Operation operation = stockService.shipStock(lines, user, store,
                    form.getRecipient(), form.getComment(), requestKey);
            log.info("Выгрузка #{} проведена: {} строк, кому='{}'", operation.getId(), lines.size(), form.getRecipient());
            return "redirect:/shipments/" + operation.getId() + "/done";

        } catch (IllegalArgumentException | IllegalStateException e) {
            return shipmentError(form, redirectAttributes, e.getMessage());
        } catch (DataIntegrityViolationException e) {
            String replay = shipmentReplay(userId, requestKey);
            if (replay != null) return replay;
            log.warn("Конфликт данных при выгрузке", e);
            return shipmentError(form, redirectAttributes, "Данные склада изменились. Проверьте остатки и повторите.");
        } catch (RuntimeException e) {
            log.error("Ошибка проведения выгрузки", e);
            return shipmentError(form, redirectAttributes, "Повторите попытку. Позиции сохранены в форме.");
        }
    }

    private String shipmentReplay(Long userId, UUID requestKey) {
        if (userId == null || requestKey == null) return null;
        return operationRepository.findByUserIdAndShipmentRequestKey(userId, requestKey)
                .map(operation -> "redirect:/shipments/" + operation.getId() + "/done").orElse(null);
    }

    private String shipmentError(ShipmentForm form, RedirectAttributes redirectAttributes, String message) {
        redirectAttributes.addFlashAttribute("error", "Выгрузка не проведена: " + message);
        redirectAttributes.addFlashAttribute("shipmentForm", form);
        return "redirect:/shipments/new";
    }

    /** Итог после проведения: «Выгрузка проведена», кнопки «Новая», «Отменить», ссылка на журнал. */
    @GetMapping("/{id}/done")
    public String donePage(@PathVariable Long id, ModelMap modelMap) {
        return showShipment(id, true, modelMap);
    }

    /** Детали выгрузки из журнала. */
    @GetMapping("/{id}")
    public String detailPage(@PathVariable Long id, ModelMap modelMap) {
        return showShipment(id, false, modelMap);
    }

    /** Отмена выгрузки: обратная операция через reverses_id, ничего не удаляется. */
    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            Operation shipment = operationRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Выгрузка не найдена"));
            if (!"SHIPMENT".equals(shipment.getType())) {
                throw new IllegalArgumentException("Это не выгрузка");
            }
            stockService.reverseOperation(id, currentUser(), "Отмена выгрузки #" + id);
            redirectAttributes.addFlashAttribute("success", "Выгрузка #" + id + " отменена, остатки возвращены на склад");
        } catch (RuntimeException e) {
            log.warn("Отмена выгрузки #{} не выполнена: {}", id, e.getMessage());
            redirectAttributes.addFlashAttribute("error", "Не удалось отменить: " + e.getMessage());
        }
        return "redirect:/shipments/" + id + "/done";
    }

    /** История выгрузок: дата, кто, кому, сколько позиций и штук; фильтр по датам и тексту. */
    @GetMapping
    public String history(@RequestParam(required = false) String from,
                          @RequestParam(required = false) String to,
                          @RequestParam(required = false) String q,
                          ModelMap modelMap) {
        LocalDate fromDate = parseDate(from, LocalDate.now().minusDays(30));
        LocalDate toDate = parseDate(to, LocalDate.now());
        Instant fromInstant = fromDate.atStartOfDay(ZoneId.systemDefault()).toInstant();
        Instant toInstant = toDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant();

        List<Operation> shipments = operationRepository.findShipmentsBetween(fromInstant, toInstant);

        // Позиции/штуки и признак отмены — двумя запросами на весь список, а не по запросу на строку (N+1).
        Set<Long> cancelledIds = new HashSet<>();
        Map<Long, int[]> summary = new HashMap<>();
        if (!shipments.isEmpty()) {
            List<Long> ids = shipments.stream().map(Operation::getId).toList();
            for (Operation reversal : operationRepository.findReversalsFor(ids)) {
                if (reversal.getReverses() != null) {
                    cancelledIds.add(reversal.getReverses().getId());
                }
            }
            for (Object[] row : movementRepository.summarizeByOperationIds(ids)) {
                summary.put(((Number) row[0]).longValue(),
                        new int[]{((Number) row[1]).intValue(), ((Number) row[2]).intValue()});
            }
        }

        String needle = (q == null || q.isBlank()) ? null : q.trim().toLowerCase();
        List<ShipmentHistoryRow> rows = new ArrayList<>();
        for (Operation op : shipments) {
            int[] sum = summary.getOrDefault(op.getId(), new int[]{0, 0});
            int positions = sum[0];
            int units = sum[1];
            String who = op.getUser() != null ? displayName(op.getUser()) : "—";
            String recipient = op.getRecipient() == null ? "" : op.getRecipient();

            if (needle != null) {
                String haystack = (recipient + " " + (op.getComment() == null ? "" : op.getComment()) + " " + who).toLowerCase();
                if (!haystack.contains(needle)) {
                    continue;
                }
            }
            rows.add(new ShipmentHistoryRow(op.getId(), op.getCreatedAt(), who, recipient,
                    positions, units, cancelledIds.contains(op.getId())));
        }

        modelMap.addAttribute("rows", rows);
        modelMap.addAttribute("from", fromDate.toString());
        modelMap.addAttribute("to", toDate.toString());
        modelMap.addAttribute("q", q);
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.current("История выгрузок")));
        return "shipments/history";
    }

    /** Строка истории выгрузок. */
    public record ShipmentHistoryRow(Long id, Instant createdAt, String who, String recipient,
                                     int positions, int units, boolean cancelled) {
    }

    private String showShipment(Long id, boolean justDone, ModelMap modelMap) {
        Operation operation = operationRepository.findById(id).orElse(null);
        if (operation == null || !"SHIPMENT".equals(operation.getType())) {
            modelMap.addAttribute("breadcrumbs", List.of(Breadcrumb.of("/", "Главная")));
            modelMap.addAttribute("error", "Выгрузка #" + id + " не найдена");
            return "shipments/show";
        }

        List<ShipmentRowDto> rows = new ArrayList<>();
        int totalUnits = 0;
        for (Movement m : movementRepository.findByOperationId(id)) {
            Variant v = m.getVariant();
            Location l = m.getLocation();

            String brandName, modelCode, sizeLabel;
            if (v.isAccessory()) {
                brandName = v.getBrand() != null ? v.getBrand().getName() : "—";
                modelCode = v.getAccessoryType() != null ? v.getAccessoryType().getName() : "Аксессуар";
                sizeLabel = "—";
            } else {
                brandName = v.getFrameModel().getBrand().getName();
                modelCode = v.getFrameModel().getCode();
                sizeLabel = ScanService.sizeLabel(v);
            }

            rows.add(new ShipmentRowDto(
                    v.getId(), v.getBarcode(),
                    brandName, modelCode,
                    v.getColorsLabel(), sizeLabel,
                    l.getId(), l.getCode(), -m.getDelta()));
            totalUnits += -m.getDelta();
        }

        modelMap.addAttribute("operation", operation);
        modelMap.addAttribute("rows", rows);
        modelMap.addAttribute("totalUnits", totalUnits);
        modelMap.addAttribute("justDone", justDone);
        modelMap.addAttribute("cancelled", operationRepository.existsByReversesId(id));
        modelMap.addAttribute("breadcrumbs", List.of(
                Breadcrumb.of("/", "Главная"),
                Breadcrumb.of("/shipments", "Выгрузки"),
                Breadcrumb.current("Выгрузка #" + id)));
        return "shipments/show";
    }

    private LocalDate parseDate(String value, LocalDate fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /**
     * Ошибки привязки формы (например, нечисловое количество) не должны отдавать белую
     * страницу 400: возвращаем кладовщика на страницу выгрузки с понятным сообщением.
     * Идентификаторы специально String (ShipmentForm), поэтому «undefined» сюда не попадает —
     * он обрабатывается в createShipment как обычная ошибка строки.
     */
    @ExceptionHandler(org.springframework.validation.BindException.class)
    public String handleBindException(org.springframework.validation.BindException e,
                                      RedirectAttributes redirectAttributes) {
        String field = e.getFieldError() != null ? e.getFieldError().getField() : "форма";
        log.warn("Форма выгрузки отклонена при привязке: {}", e.getMessage());
        redirectAttributes.addFlashAttribute("error",
                "Выгрузка не проведена: неверно заполнено поле «" + field + "». Проверьте значения и попробуйте ещё раз.");
        if (e.getTarget() instanceof ShipmentForm failedForm) {
            redirectAttributes.addFlashAttribute("shipmentForm", failedForm);
        }
        return "redirect:/shipments/new";
    }

    private AppUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return appUserRepository.findByUsername(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Пользователь не найден"));
    }

    private String displayName(AppUser user) {
        return user.getFullName() != null && !user.getFullName().isBlank()
                ? user.getFullName() : user.getUsername();
    }

    /** Идентификаторы приходят строками: «undefined»/мусор не должны ронять привязку в 400. */
    private Long parseId(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
