#!/usr/bin/env bash
# Резервная копия базы данных PostgreSQL.
#
# Запускается НА СЕРВЕРЕ из каталога развёртывания:
#     cd /opt/warehouse && ./deploy/backup.sh
#
# Копия снимается утилитой pg_dump внутри контейнера db (наружу порт БД не открыт),
# сжимается gzip и кладётся в backups/. Хранятся последние 14 копий — диск на 30 ГБ.
#
# Пример cron (см. README, раздел «Развёртывание»):
#     30 3 * * * cd /opt/warehouse && ./deploy/backup.sh >> /var/log/warehouse-backup.log 2>&1

source "$(dirname "$0")/_common.sh"

require_cmd docker
cd "$REMOTE_DIR"

if [ ! -f .env ]; then
    echo "Ошибка: не найден $REMOTE_DIR/.env. Скопируйте .env.example в .env и заполните пароли." >&2
    exit 1
fi

# Значения читаем из .env, чтобы пароль не пришлось вводить руками.
set -a
# shellcheck disable=SC1091
source ./.env
set +a

BACKUPS_DIR="$(backups_dir)"
mkdir -p "$BACKUPS_DIR"

STAMP="$(date +%Y-%m-%d_%H-%M)"
FILE="$BACKUPS_DIR/warehouse-${STAMP}.sql.gz"

echo "[$(date '+%F %T')] Резервная копия БД ${POSTGRES_DB:-warehouse} → $FILE"

# -T: без TTY (для cron). pg_dump выполняется внутри контейнера db, в сеть наружу не выходим.
if docker compose "${COMPOSE_FILES[@]}" exec -T "$DB_SERVICE" \
        pg_dump -U "${POSTGRES_USER:-warehouse}" -d "${POSTGRES_DB:-warehouse}" --clean --if-exists \
        | gzip -9 > "$FILE"; then
    echo "[$(date '+%F %T')] Готово: $(du -h "$FILE" | cut -f1)"
else
    echo "Ошибка: pg_dump завершился неудачно, файл $FILE удалён." >&2
    rm -f "$FILE"
    exit 1
fi

# Оставляем последние 14 копий, более старые удаляем. Имена отсортированы по дате.
KEEP=14
mapfile -t OLD < <(ls -1t "$BACKUPS_DIR"/warehouse-*.sql.gz 2>/dev/null | tail -n +"$((KEEP + 1))")
if [ "${#OLD[@]}" -gt 0 ]; then
    echo "Удаляю старые копии (${#OLD[@]} шт., оставляю последние $KEEP):"
    printf '  %s\n' "${OLD[@]}"
    rm -f "${OLD[@]}"
fi
