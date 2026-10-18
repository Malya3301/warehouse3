# Складской учёт оптических оправ

Веб-система для оптового поставщика оправ для очков (складской учёт, размещение по ячейкам, образцы в чемоданах, открытые заказы магазинов).

## Стек технологий
- Java 21
- Spring Boot 4.0.x
- Hibernate 7.x
- PostgreSQL 17
- Flyway
- Thymeleaf, Bootstrap 5 (локально в static/, без CDN)
- Spring Security

---

## Требования к окружению
- Установленная Java (JDK 21): убедитесь, что `JAVA_HOME` указывает на JDK 21.
- PostgreSQL 17, запущенный на порту 5432.
- Базы данных:
  - `warehouse` — рабочая база данных.
  - `warehouse_test` — база данных для прогона тестов.

Создание баз данных в PostgreSQL:
```bash
psql -h 127.0.0.1 -U postgres -c "CREATE DATABASE warehouse;"
psql -h 127.0.0.1 -U postgres -c "CREATE DATABASE warehouse_test;"
```

---

## Конфигурация и запуск

### Учётные данные для локальной разработки:
- **Логин:** `admin`
- **Пароль:** `admin`
*(Также доступны: `manager` / `manager`, `warehouse` / `warehouse`, `rep` / `rep`).

> **Внимание:** В боевой среде (профиль `prod`) пароли и подключение к БД задаются переменными
> окружения — см. `.env.example` и раздел [Развёртывание](#развёртывание). В профиле `prod`
> значения по умолчанию (`admin`/`admin`) не действуют: без `APP_ADMIN_PASSWORD` приложение
> не стартует.

### Команды Maven Wrapper (`./mvnw`):

#### 1. Сборка проекта
```bash
./mvnw clean compile
```

#### 2. Запуск автотестов
```bash
./mvnw test
```

#### 3. Запуск приложения
```bash
./mvnw spring-boot:run
```
После старта приложение доступно по адресу: [http://localhost:8080](http://localhost:8080).

---

## Развёртывание

Сервер рассчитан на 2 vCPU и 2 ГБ RAM (плюс ОС и nginx). Приложение и PostgreSQL запускаются
в Docker; наружу порт отдаёт только nginx — он проксирует HTTPS на `127.0.0.1:8080`.

### Состав

| Файл | Назначение |
|------|------------|
| `Dockerfile` | Образ приложения: Eclipse Temurin JRE 21, готовый jar, запуск не от root |
| `docker-compose.yml` | Сервисы `app` и `db` на готовых образах (для сервера) |
| `docker-compose.build.yml` | Переопределение: добавляет `build` для образа `app` |
| `.env.example` | Образец переменных окружения (реальный `.env` не коммитится) |
| `deploy/push.sh` | Сборка jar у вас и выкладка на сервер |
| `deploy/update.sh` | Обновление на сервере: backup -> пересборка -> перезапуск |
| `deploy/backup.sh` | Резервная копия БД (pg_dump, gzip, хранятся последние 14) |
| `deploy/restore.sh` | Восстановление из резервной копии |

### Первый запуск

1. Подготовьте сервер (один раз): Docker и Docker Compose, каталог `/opt/warehouse`,
   ssh-доступ под псевдонимом `warehouse` (`~/.ssh/config`).
2. Соберите и залейте приложение со своего компьютера (jar собирается ЛОКАЛЬНО, на сервере
   сборки нет — там мало памяти):

   ```bash
   ./deploy/push.sh
   ```

   Скрипт выполнит `./mvnw -DskipTests package`, положит jar (под именем `warehouse.jar`),
   `Dockerfile`, оба compose-файла, `deploy/` и `.env.example` в `/opt/warehouse` и запустит
   `docker compose up -d --build`. Тома и `.env` на сервере он не трогает.

   При самом первом запуске файла `.env` на сервере ещё нет: скрипт зальёт файлы, а затем
   остановится и попросит создать `.env` (шаг 3). После создания `.env` запустите `./deploy/push.sh`
   ещё раз — он пересоберёт образ и поднимет контейнеры.

3. На сервере создайте файл переменных окружения и заполните пароли:

   ```bash
   cd /opt/warehouse
   cp .env.example .env
   nano .env          # POSTGRES_PASSWORD и APP_ADMIN_PASSWORD обязательны
   chmod 600 .env
   docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build
   ```

4. Проверьте запуск:

   ```bash
   docker compose -f docker-compose.yml -f docker-compose.build.yml ps
   curl -f http://127.0.0.1:8080/login    # должно вернуть страницу входа
   ```

   Схема БД создаётся миграциями Flyway при первом старте; администратор — из `APP_ADMIN_PASSWORD`.

### Обновление версии

```bash
./deploy/push.sh
```

С вашего компьютера: собрать и залить новый jar. Если jar уже на сервере и нужно просто
пересобрать и перезапустить:

```bash
cd /opt/warehouse && ./deploy/update.sh    # сначала снимет резервную копию
```

### Резервное копирование и восстановление

```bash
cd /opt/warehouse
./deploy/backup.sh                       # снимок БД в backups/warehouse-ГГГГ-ММ-ДД_ЧЧ-ММ.sql.gz
./deploy/restore.sh                      # выбрать копию из списка (спросит подтверждение)
./deploy/restore.sh backups/warehouse-2026-10-19_03-30.sql.gz
```

Копии сжимаются и хранятся в количестве не более 14 штук (старые удаляются автоматически).

Ночной бэкап по cron (запускать от пользователя с доступом к Docker):

```cron
# /etc/cron.d/warehouse-backup — резервная копия каждый день в 03:30
30 3 * * * root cd /opt/warehouse && ./deploy/backup.sh >> /var/log/warehouse-backup.log 2>&1
```

Проверка свободного места (диск на 30 ГБ):

```bash
df -h                 # место на разделе
docker system df      # место под образы, контейнеры и тома
docker image prune -f # удалить неиспользуемые образы (старые версии приложения)
```

### Просмотр логов

Логи контейнеров ограничены (10 МБ на файл, 3 файла), поэтому диск не забьётся.

```bash
cd /opt/warehouse
docker compose -f docker-compose.yml -f docker-compose.build.yml logs -f app    # приложение
docker compose -f docker-compose.yml -f docker-compose.build.yml logs -f db     # база
docker compose -f docker-compose.yml -f docker-compose.build.yml logs --tail=200 app
```

### Смена пароля администратора

> Пароль администратора перезаписывается из `APP_ADMIN_PASSWORD` при каждом перезапуске
> приложения, поэтому менять его нужно в `.env`, а не в интерфейсе.

```bash
cd /opt/warehouse
nano .env          # измените APP_ADMIN_PASSWORD
docker compose -f docker-compose.yml -f docker-compose.build.yml up -d app
```

При старте пароль администратора приводится к значению из `.env` (в профиле prod). Пароли
остальных ролей (`APP_MANAGER_PASSWORD` и т. д.) меняются так же; если переменная пуста,
пароль в базе не трогается.

### Переменные окружения

| Переменная | Обязательна | Описание |
|------------|-------------|----------|
| `POSTGRES_DB` | да | Имя базы (по умолчанию `warehouse`) |
| `POSTGRES_USER` | да | Пользователь БД (по умолчанию `warehouse`) |
| `POSTGRES_PASSWORD` | **да** | Пароль БД; без него контейнеры не стартуют |
| `APP_ADMIN_PASSWORD` | **да** | Пароль администратора; без него приложение не стартует |
| `APP_MANAGER_PASSWORD` | нет | Пароль руководителя (роль создаётся только при непустом значении) |
| `APP_WAREHOUSE_PASSWORD` | нет | Пароль кладовщика |
| `APP_REPRESENTATIVE_PASSWORD` | нет | Пароль представителя |
| `APP_PORT` | нет | Порт на `127.0.0.1` хоста (по умолчанию `8080`) |
| `APP_IMAGE` | нет | Имя образа приложения (по умолчанию `warehouse-app:latest`) |
| `JAVA_TOOL_OPTIONS` | нет | Параметры JVM (по умолчанию `-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k`) |
| `TZ` | нет | Часовой пояс контейнеров (по умолчанию `Europe/Moscow`) |

### Ограничения ресурсов

| Сервис | Лимит памяти | Настройки |
|--------|--------------|-----------|
| `app` | 768 МБ | JVM: `MaxRAMPercentage=60`, `UseSerialGC`; Hikari pool 6; Tomcat: 40 потоков |
| `db` | 384 МБ | `shared_buffers=128MB`, `max_connections=30`, `work_mem=4MB`, `effective_cache_size=512MB` |
