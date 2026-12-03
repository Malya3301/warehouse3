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

Сервер рассчитан на 2 vCPU и 2 ГБ RAM (плюс ОС и обратный прокси).
В Docker запускаются приложение, PostgreSQL и контейнер резервного копирования.
На сервере nginx может проксировать HTTPS на `127.0.0.1:8080`.
Для локального компьютера можно подключить [Caddy из Compose](#доступ-с-телефона-через-публичный-ip).

### Состав

| Файл | Назначение |
|------|------------|
| `Dockerfile` | Образ приложения: Eclipse Temurin JRE 21, готовый jar, запуск не от root |
| `docker-compose.yml` | Сервисы `app`, `db` и `backup` |
| `docker-compose.build.yml` | Переопределение: добавляет `build` для образа `app` |
| `docker-compose.public.yml` | Публичный HTTPS через Caddy |
| `.env.example` | Образец переменных окружения (реальный `.env` не коммитится) |
| `deploy/push.sh` | Сборка jar у вас и выкладка на сервер |
| `deploy/update.sh` | Обновление на сервере: backup -> пересборка -> перезапуск |
| `deploy/backup-worker.sh` | Ручные и ежедневные копии из контейнера `backup` |
| `deploy/backup.sh`, `deploy/restore.sh` | Копии в формате SQL.gz и их восстановление |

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

Откройте меню аккаунта администратора → **Резервные копии** → **Создать резервную копию**.
На странице видны состояние запроса, время, имя и размер последнего готового файла.
Контейнер `backup` также создаёт копию ежедневно в 03:30 по Москве.
Для другого времени укажите `BACKUP_TIME=04:00` в `.env` и примените конфигурацию
через `docker compose up -d`. Если компьютер пропустил время, копия за текущий
день запускается после включения компьютера и контейнеров.

Файлы `.dump` сохраняются в `backups/automatic` рядом с Compose-файлом.
Хранятся последние 14 ручных и 14 автоматических копий. Скопируйте нужные архивы
на отдельный диск или в защищённое хранилище, чтобы пережить отказ диска компьютера.
Копия содержит базу PostgreSQL, включая складские данные и пользователей.

Чтобы проверить восстановление, создайте отдельную пустую базу `warehouse_restore_test`.
Подставьте фактического пользователя PostgreSQL вместо `warehouse`, если меняли
`POSTGRES_USER`, и имя файла вместо `ИМЯ_ФАЙЛА.dump`. Выполните команды из каталога проекта.

```bash
docker compose exec db createdb -U warehouse warehouse_restore_test
docker compose exec backup pg_restore -d warehouse_restore_test --no-owner --no-acl --exit-on-error /backups/ИМЯ_ФАЙЛА.dump
docker compose exec db psql -U warehouse -d warehouse_restore_test -c "SELECT count(*) FROM movements"
```

Для старого формата SQL.gz доступны отдельные скрипты. Скрипт восстановления
заменяет содержимое рабочей базы и спрашивает подтверждение.

```bash
cd /opt/warehouse
./deploy/backup.sh                       # снимок БД в backups/warehouse-ГГГГ-ММ-ДД_ЧЧ-ММ.sql.gz
./deploy/restore.sh                      # выбрать копию из списка (спросит подтверждение)
./deploy/restore.sh backups/warehouse-2026-10-19_03-30.sql.gz
```

Скрипт `backup.sh` хранит последние 14 копий SQL.gz. Если он уже запускается по cron,
отключите это расписание, когда проверите автоматическое копирование в Docker.

Проверка свободного места (диск на 30 ГБ):

```bash
df -h                 # место на разделе
docker system df      # место под образы, контейнеры и тома
docker image prune -f # удалить неиспользуемые образы (старые версии приложения)
```

### Доступ с телефона через публичный IP

1. Проверьте **WAN IPv4** в панели роутера и сравните его с IPv4, который показывает
   сервис проверки IP с домашнего компьютера без VPN. Если адреса различаются или
   WAN-адрес находится в диапазонах `10.0.0.0/8`, `172.16.0.0/12`,
   `192.168.0.0/16`, `100.64.0.0/10`, уточните у провайдера, как получить доступный
   извне **статический публичный IPv4**. Обычно он назначается роутеру.
2. Закрепите локальный адрес компьютера в DHCP роутера, например `192.168.1.50`.
   В разделе «Переадресация портов» направьте входящий TCP **80 → 80** и **443 → 443**
   на этот адрес. Разрешите входящие TCP 80 и 443 в брандмауэре компьютера.
3. В панели, которая управляет DNS домена (Sprintbox, если DNS обслуживается там),
   создайте запись типа **A** для `sklad` со значением публичного IPv4. Если для
   этого имени есть запись AAAA, убедитесь, что она ведёт на рабочий IPv6, или уберите её.
4. В `.env` укажите `WAREHOUSE_DOMAIN=sklad.example.ru`, подставив ваше имя.
   Запустите Docker Desktop в режиме Linux-контейнеров. В PowerShell из каталога проекта
   соберите новый JAR и запустите приложение с HTTPS.

   ```powershell
   .\mvnw.cmd -DskipTests package
   Copy-Item target\warehouse-0.0.1-SNAPSHOT.jar warehouse.jar
   docker compose -f docker-compose.yml -f docker-compose.build.yml -f docker-compose.public.yml up -d --build
   ```

   Caddy запрашивает сертификат после того, как DNS указывает на роутер и порты доступны.
   Установите для приложения и базы отдельные пароли в `.env` перед открытием портов.
   Для внешнего подключения публикуются только 80 и 443. У приложения есть локальный
   порт 8080, а PostgreSQL доступен внутри Docker.
5. С телефона выключите Wi‑Fi и откройте `https://sklad.example.ru`. Войдите в систему,
   проверьте доступ к камере на странице сканирования. Компьютер и Docker должны
   оставаться запущенными. Если сайт недоступен, проверьте логи командой
   `docker compose -f docker-compose.yml -f docker-compose.public.yml logs https`.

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
| `BACKUP_TIME` | нет | Время ежедневной копии в часовом поясе `TZ` (по умолчанию `03:30`) |
| `WAREHOUSE_DOMAIN` | для HTTPS | Домен склада без `https://` для `docker-compose.public.yml` |

### Ограничения ресурсов

| Сервис | Лимит памяти | Настройки |
|--------|--------------|-----------|
| `app` | 768 МБ | JVM: `MaxRAMPercentage=60`, `UseSerialGC`; Hikari pool 6; Tomcat: 40 потоков |
| `db` | 384 МБ | `shared_buffers=128MB`, `max_connections=30`, `work_mem=4MB`, `effective_cache_size=512MB` |
