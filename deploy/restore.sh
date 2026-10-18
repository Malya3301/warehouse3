#!/usr/bin/env bash
# Восстановление базы данных из резервной копии.
#
# Запускается НА СЕРВЕРЕ из каталога развёртывания:
#     cd /opt/warehouse && ./deploy/restore.sh                 # выбрать копию из списка
#     cd /opt/warehouse && ./deploy/restore.sh backups/warehouse-2026-10-19_03-30.sql.gz
#
# ВНИМАНИЕ: текущее содержимое базы будет заменено данными из копии.
# Скрипт заново создаёт схему из копии (pg_dump с --clean --if-exists),
# но НЕ откатывает миграции Flyway к более старой версии автоматически.

source "$(dirname "$0")/_common.sh"

require_cmd docker
cd "$REMOTE_DIR"

if [ ! -f .env ]; then
    echo "Ошибка: не найден $REMOTE_DIR/.env. Скопируйте .env.example в .env и заполните пароли." >&2
    exit 1
fi

set -a
# shellcheck disable=SC1091
source ./.env
set +a

BACKUPS_DIR="$(backups_dir)"

# Копия либо передана аргументом, либо выбирается из списка.
FILE="${1:-}"
if [ -z "$FILE" ]; then
    mapfile -t COPIES < <(ls -1t "$BACKUPS_DIR"/warehouse-*.sql.gz 2>/dev/null || true)
    if [ "${#COPIES[@]}" -eq 0 ]; then
        echo "В каталоге $BACKUPS_DIR нет ни одной копии. Сначала выполните ./deploy/backup.sh" >&2
        exit 1
    fi
    echo "Доступные копии (от новых к старым):"
    for i in "${!COPIES[@]}"; do
        printf '  %2d) %s (%s)\n' "$((i + 1))" "${COPIES[$i]}" "$(du -h "${COPIES[$i]}" | cut -f1)"
    done
    read -r -p "Номер копии для восстановления (Enter — отмена): " NUMBER
    if [ -z "$NUMBER" ]; then
        echo "Отменено."
        exit 0
    fi
    if ! [[ "$NUMBER" =~ ^[0-9]+$ ]] || [ "$NUMBER" -lt 1 ] || [ "$NUMBER" -gt "${#COPIES[@]}" ]; then
        echo "Ошибка: неверный номер." >&2
        exit 1
    fi
    FILE="${COPIES[$((NUMBER - 1))]}"
fi

if [ ! -f "$FILE" ]; then
    echo "Ошибка: файл $FILE не найден." >&2
    exit 1
fi

echo
echo "Будет восстановлена база '${POSTGRES_DB:-warehouse}' из копии:"
echo "    $FILE"
echo "Текущие данные в базе будут ЗАМЕНЕНЫ."
read -r -p "Введите 'yes' для продолжения: " ANSWER
if [ "$ANSWER" != "yes" ]; then
    echo "Отменено."
    exit 0
fi

# На всякий случай снимаем копию текущего состояния перед восстановлением.
echo "Сначала сохраняю текущее состояние (на случай отката)..."
"$SCRIPT_DIR/backup.sh"

echo "Восстанавливаю..."
# Имя БД и пользователь pg_restore берёт из самой копии, поэтому параметры минимальны.
if gunzip -c "$FILE" | docker compose "${COMPOSE_FILES[@]}" exec -T "$DB_SERVICE" \
        psql -U "${POSTGRES_USER:-warehouse}" -d "${POSTGRES_DB:-warehouse}" -v ON_ERROR_STOP=1 -q; then
    echo "Готово. Перезапустите приложение, чтобы сбросить соединения:"
    echo "    docker compose ${COMPOSE_FILES[*]} restart $APP_SERVICE"
else
    echo "Ошибка: восстановление завершилось неудачно." >&2
    exit 1
fi
