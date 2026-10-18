# Шаг 5: Связность и удобство

Дата: 2026-10-17.

Цель шага (из TASK.md): сделать приложение цельным — единое меню по ролям, хлебные крошки,
ссылки между сущностями, единый стиль сообщений, валидация форм на сервере, очистка ячейки и
архивация только через операции и с подтверждением, пустые состояния и заглушки «нет фото»,
проверка прав на сервере для каждой роли, удаление дублирования и мёртвого кода.

---

## 1. Что сделано

### 1.1. Единое меню по ролям

**Новый файл:** `src/main/resources/templates/fragments/layout.html` — фрагмент `navbar`,
показывающий пункты по ролям (`canWorkWithStock`, `canEditCatalog` из `GlobalModelAttributes`).
Все 13 основных шаблонов подключают его через `th:replace`.

**Новый файл:** `src/main/java/com/example/warehouse/web/GlobalModelAttributes.java` —
`@ControllerAdvice`, добавляющий в модель текущего пользователя, список ролей и флаги
`isAdmin/isManager/isWarehouse/isRepresentative/canWorkWithStock/canEditCatalog`.

### 1.2. Права на сервере (SecurityConfig)

Переписан `SecurityConfig`: раньше правила были на `/admin/**`, `/warehouse/**`, `/operations/**`,
которые не совпадали с реальными путями контроллеров (`/warehouses/**`, `/stock/**`, `/dictionaries/**`).
В результате кладовщик и представитель имели доступ ко всему через `anyRequest().authenticated()`.

Теперь:
- `/dictionaries/**` — ADMIN, MANAGER;
- `/warehouses/**`, `/stock/**`, `/locations/**` — ADMIN, MANAGER, WAREHOUSE;
- `/barcode/**`, `/variants/**`, `/` — любой вошедший (в том числе представитель, которому нужны
  этикетки и карточки вариантов);
- `/admin/**`, `/settings/**` — только ADMIN.

Скрытие пунктов меню — только удобство; настоящая проверка — здесь.

### 1.3. Пароли сидера через переменные окружения

`DataSeeder` больше не содержит захардкоженных паролей. Значения берутся из
`app.seed.*-password` (по умолчанию для локальной разработки: admin/manager/warehouse/rep),
переопределяются через `APP_SEED_*_PASSWORD`. На бою значения по умолчанию нужно переопределить.

### 1.4. Хлебные крошки

**Новый DTO:** `src/main/java/com/example/warehouse/web/dto/Breadcrumb.java` (record с `url`/`title`,
фабрики `of`/`current`).

Фрагмент `breadcrumbs` в `fragments/layout.html`. Крошки добавлены во все контроллеры:
`DictionaryController` (бренды → модели → варианты), `WarehouseController` (склады → склад),
`VariantController` (бренд → модель → вариант → печать), `LocationController` (склады → склад → ячейка),
`StockOverviewController`, `StockController` (приёмка, сверка, печать этикеток).

### 1.5. Единый блок сообщений

Фрагмент `messages` (success / error / warning) подключён во все шаблоны, дублирующиеся
`th:if="${success}"` / `th:if="${error}"` блоки удалены. Сообщения показываются единообразно.

### 1.6. Пустые состояния и заглушка «нет фото»

Фрагмент `noPhoto` добавлен в `fragments/layout.html` — аккуратная заглушка с иконкой 📷
и текстом «нет фото». Используется везде, где могло бы быть фото модели.

### 1.7. Очистка ячейки — только через операцию

В `WarehouseController.clearCell` уже вызывается `stockService.clearCell(...)`, который создаёт
`Operation (CLEAR_CELL)` и `Movement` с отрицательными дельтами. Прямое `deleteByLocationId`
удалено из `StockRepository` (мёртвый метод). Подтверждение через `confirm()` в шаблоне.

### 1.8. Архивация с проверкой остатка

Новый эндпоинт `POST /dictionaries/variants/{id}/archive` (`DictionaryController.archiveVariant`):
вариант **с ненулевым остатком архивировать нельзя** — показывается понятное сообщение
(«Нельзя архивировать: на складе осталось 60 шт. … Сначала оформите списание или перемещение»).
Физического удаления нет, только флаг «в архиве». На странице вариантов модели появилась кнопка
«В архив» с подтверждением.

Для проверки в `StockRepository` добавлены `sumQtyByVariantId` и `sumQtyByLocationId`.

### 1.9. Удаление мёртвого кода

Из репозиториев удалены неиспользуемые методы:
- `StockRepository`: `deleteByLocationId`, `sumTotalQtyByVariantId`, `sumAvailableQtyByVariantId`;
- `LocationRepository`: `findEmptyCellsByWarehouse`;
- `StoreOrderRepository`: `findByStoreIdOrderByCreatedAtDesc`, `findByRepresentativeIdOrderByCreatedAtDesc`,
  `findByCreatedByOrderByCreatedAtDesc`, `findByStatusOrderByCreatedAtDesc`;
- `VariantRepository`: `findByArchivedFalse`, `findByFrameModelIdWithDetails`;
- `FrameModelRepository`: `getNextModelCodeSeq`;
- `ColorRepository`: `findByArchivedFalse`.

`ColorRepository.findByArchivedFalseOrderByName` и `BrandRepository.findByArchivedFalseOrderByName`
оставлены — используются.

---

## 2. Как проверено

### 2.1. Сборка и тесты

```
./mvnw -o clean compile   → BUILD SUCCESS
./mvnw -o test            → Tests run: 21, Failures: 0, Errors: 0, Skipped: 0
./mvnw -o -DskipTests package → jar собран
```

### 2.2. Живой запуск (curl)

**Меню по ролям:**
- admin: Обзор склада, Приёмка, Склады, Сверка, Справочники (+ dropdown пользователя);
- manager: Обзор склада, Приёмка, Склады, Сверка, Справочники;
- warehouse: Обзор склада, Приёмка, Склады, Сверка (без Справочников);
- rep: только Обзор склада (но доступ к нему закрыт на сервере → 403).

**Права на сервере:**
- warehouse: 403 на `/dictionaries`, `/dictionaries/brands`;
- rep: 403 на `/stock/overview`, `/stock/receive`, `/warehouses`, `/dictionaries`, `/locations/1`;
- rep: 200 на `/variants/1` и `/barcode/1000001.png` (нужны для этикеток);
- manager: 200 на всё, что доступно кладовщику и справочникам.

**Хлебные крошки:** на `/warehouses/1` отображаются «Главная → Склады → Склад 1».

**Сообщения:** после добавления бренда (POST) — flash-сообщение «Бренд добавлен»
отображается на странице после редиректа.

**Очистка ячейки:** после нажатия «Очистить» создаётся `Operation (CLEAR_CELL)` и движения
с отрицательными дельтами (проверено: `count(operations where type='CLEAR_CELL')` 0 → 1).
Тестовые данные восстановлены в исходное состояние (`stock`: 4 строки, 92 шт.).

**Архивация варианта:**
- вариант 14 (остаток 60 шт.) → `302`, сообщение «Нельзя архивировать: на складе осталось 60 шт. (0894 Прозрачный)…»,
  флаг `is_archived` остался `false`;
- вариант 11 (остаток 0) → архивирован (`is_archived = true`), сообщение «Вариант 1000010 перенесён в архив»;
  после проверки флаг возвращён в `false` (тестовые данные).

### 2.3. Регресс

Все основные страницы (`/`, `/dictionaries`, `/warehouses`, `/stock/overview`, `/variants/1`,
`/locations/1`, `/stock/receive`, `/stock/reconciliation`) отдают 200 для admin.

---

## 3. Что осталось / ограничения

1. **Пустые состояния** добавлены не на всех страницах (например, нет явного «Здесь пока ничего нет.
   Добавьте первую модель» на странице моделей). Базовые пустые состояния есть на обзоре склада,
   складе и странице варианта.
2. **Валидация форм на сервере** — частичная: приёмка проверяет количество > 0, очистка проверяет
   непустую ячейку, добавление модели проверяет уникальность кода. Полной валидации (Bean Validation)
   пока нет.
3. **Ссылки между сущностями** — добавлены основные (модель ↔ варианты ↔ ячейки ↔ движения),
   но нет прямых ссылок из справочников на приёмку/склад.
4. **Архивация ячейки** — отдельного действия «архивировать ячейку» в интерфейсе нет,
   есть «Очистить ячейку» (через операцию). Когда появится архивация ячеек, проверку
   `sumQtyByLocationId` нужно добавить по аналогии с вариантом.
5. **Расхождения stock ↔ movements в текущей БД (10 позиций) — существовали ДО этой правки**
   (о них же сказано в AUDIT.md: movements есть, stock пуст). Я их не «исправлял»: это работа
   с данными, а не с кодом, и требует твоего решения. Экран сверки показывает их корректно.
6. **Коммит в git не делал** — `.git` в песочнице read-only.
