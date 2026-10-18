#!/usr/bin/env bash
# Сборка и выкладка приложения на сервер. Запускается НА ВАШЕМ КОМПЬЮТЕРЕ
# из корня проекта:  ./deploy/push.sh
#
# Шаги:
#   1) локально собирается неизменяемый jar (Maven Wrapper);
#   2) rsync по ssh кладёт на сервер jar, Dockerfile, compose-файлы, deploy/ и .env.example;
#   3) на сервере выполняется docker compose up -d --build.
#
# Не передаются и не трогаются: .env, .git, .idea, target (кроме нужного jar), backups, uploads.
# Тома НЕ удаляются: down -v нигде не вызывается.
#
# Настройки (при необходимости переопределите):
#   WAREHOUSE_SERVER      — ssh-псевдоним сервера (по умолчанию: warehouse)
#   WAREHOUSE_REMOTE_DIR  — каталог на сервере (по умолчанию: /opt/warehouse)
#   WAREHOUSE_SKIP_BUILD=1 — не собирать jar (использовать уже собранный target/*.jar)

source "$(dirname "$0")/_common.sh"

require_cmd rsync
require_cmd ssh

cd "$PROJECT_DIR"

# --- 1. Сборка jar -----------------------------------------------------------
JAR_NAME="warehouse-0.0.1-SNAPSHOT.jar"
if [ "${WAREHOUSE_SKIP_BUILD:-0}" = "1" ]; then
    echo "Пропускаю сборку (WAREHOUSE_SKIP_BUILD=1)."
else
    require_cmd ./mvnw
    echo "[$(date '+%F %T')] Собираю jar: ./mvnw -DskipTests package"
    ./mvnw -DskipTests package
fi

JAR_PATH="target/$JAR_NAME"
if [ ! -f "$JAR_PATH" ]; then
    echo "Ошибка: не найден $JAR_PATH. Соберите проект: ./mvnw -DskipTests package" >&2
    exit 1
fi

# Копируем jar в корень под именем warehouse.jar — так его ждёт Dockerfile (ARG JAR_FILE).
cp -f "$JAR_PATH" ./warehouse.jar
echo "Jar готов: $(du -h ./warehouse.jar | cut -f1)"

# --- 2. Заливка файлов на сервер --------------------------------------------
# Проверяем готовность сервера ДО заливки, чтобы не получить непонятную ошибку.
if ! ssh "$SERVER" "command -v rsync >/dev/null 2>&1"; then
    echo "Ошибка: на сервере $SERVER не найден rsync (нужен для заливки файлов)." >&2
    echo "Установите его: ssh $SERVER 'apt-get update && apt-get install -y rsync'" >&2
    exit 1
fi

echo "[$(date '+%F %T')] Заливаю файлы на $SERVER:$REMOTE_DIR"
ssh "$SERVER" "mkdir -p '$REMOTE_DIR' '$REMOTE_DIR/deploy'"

# jar, Dockerfile и compose-файлы — прямо в каталог развёртывания.
# ВАЖНО: без --delete — иначе rsync снёс бы на сервере .env и backups/.
rsync -av \
      ./warehouse.jar ./Dockerfile ./docker-compose.yml ./docker-compose.build.yml \
      "$SERVER:$REMOTE_DIR/"

# Скрипты deploy/ и образец .env — отдельно, чтобы не перетереть .env на сервере.
rsync -av --exclude '.env' ./deploy/ "$SERVER:$REMOTE_DIR/deploy/"
rsync -av ./.env.example "$SERVER:$REMOTE_DIR/"

# --- 3. Пересборка и перезапуск на сервере -----------------------------------
# Без .env compose упадёт с непонятной ошибкой — останавливаемся и подсказываем.
# Проверка идёт после заливки: так на самом первом запуске .env.example уже лежит на сервере.
if ! ssh "$SERVER" "test -f '$REMOTE_DIR/.env'"; then
    echo "Ошибка: на сервере нет файла $REMOTE_DIR/.env — запуск контейнеров отменён." >&2
    echo "Создайте .env из .env.example и заполните пароли:" >&2
    echo "    ssh $SERVER 'cd $REMOTE_DIR && cp .env.example .env && chmod 600 .env && nano .env'" >&2
    echo "Обязательны POSTGRES_PASSWORD и APP_ADMIN_PASSWORD. Затем повторите ./deploy/push.sh" >&2
    exit 1
fi

echo "[$(date '+%F %T')] Пересобираю образ и перезапускаю контейнеры на сервере"
ssh "$SERVER" "cd '$REMOTE_DIR' && docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build"

echo "[$(date '+%F %T')] Готово. Логи: ssh $SERVER 'cd $REMOTE_DIR && docker compose logs -f app'"
