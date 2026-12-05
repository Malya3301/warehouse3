#!/bin/sh
set -eu
umask 077

control=${BACKUP_CONTROL_DIR:-/control}
backups=${BACKUP_OUTPUT_DIR:-/backups}
backup_time=${BACKUP_TIME:-03:30}
keep=14
app_group=1001

if ! printf '%s\n' "$backup_time" | grep -Eq '^([01][0-9]|2[0-3]):[0-5][0-9]$'; then
    echo "BACKUP_TIME должен быть в формате ЧЧ:ММ." >&2
    exit 1
fi

if [ ! -d "$control" ] || [ ! -d "$backups" ] || [ ! -w "$control" ] || [ ! -w "$backups" ]; then
    echo "Недоступен том очереди или каталог резервных копий." >&2
    exit 1
fi

# Готовые архивы доступны приложению только на чтение; временные остаются приватными.
chgrp "$app_group" "$backups"
chmod 750 "$backups"
find "$backups" -maxdepth 1 -type f \( -name 'warehouse-daily-*.dump' -o -name 'warehouse-manual-*.dump' \) \
    -exec chgrp "$app_group" {} + -exec chmod 640 {} +

archive_tmp=
state_tmp=
cleanup() {
    if [ -n "$archive_tmp" ]; then rm -f -- "$archive_tmp"; fi
    if [ -n "$state_tmp" ]; then rm -f -- "$state_tmp"; fi
}
trap cleanup EXIT
trap 'exit 143' TERM
trap 'exit 130' INT
rm -f -- "$control/running"

write_state() {
    state_tmp=$(mktemp "$control/.state.XXXXXX")
    printf '%s\n' "$2" > "$state_tmp"
    chmod 644 "$state_tmp"
    mv -f -- "$state_tmp" "$control/$1"
    state_tmp=
}

prune_backups() {
    for mode in daily manual; do
        # Имена создаёт только этот процесс. Сортируем по отметке времени UTC в имени.
        find "$backups" -maxdepth 1 -type f -name "warehouse-$mode-*.dump" -print |
            sort -r | tail -n "+$((keep + 1))" |
            while IFS= read -r old; do rm -f -- "$old"; done
    done
}

make_backup() {
    mode=$1
    write_state running "$mode"
    stamp=$(date -u '+%Y%m%dT%H%M%SZ')
    if archive_tmp=$(mktemp "$backups/.warehouse-$mode-$stamp-XXXXXX"); then
        filename=${archive_tmp##*/}
        filename=${filename#.}.dump
        if pg_dump --format=custom --no-owner --no-acl --file="$archive_tmp" &&
            pg_restore --list "$archive_tmp" >/dev/null &&
            bytes=$(wc -c < "$archive_tmp") &&
            chgrp "$app_group" "$archive_tmp" && chmod 640 "$archive_tmp" &&
            mv -- "$archive_tmp" "$backups/$filename"; then
            archive_tmp=
            finished=$(date -u '+%Y-%m-%dT%H:%M:%SZ')
            entry=$(printf 'finished=%s\nfile=%s\nbytes=%s' "$finished" "$filename" "$bytes")
            write_state last-success "$entry"
            write_state last-result "$(printf 'state=SUCCESS\n%s' "$entry")"
            echo "Резервная копия готова: $filename ($bytes байт)."
            prune_backups
            return
        fi
        cleanup
        archive_tmp=
    fi

    finished=$(date -u '+%Y-%m-%dT%H:%M:%SZ')
    write_state last-result "$(printf 'state=FAILED\nfinished=%s' "$finished")"
    echo "Резервное копирование завершилось ошибкой. Проверьте подключение к БД и свободное место." >&2
}

schedule=$(printf '%s' "$backup_time" | tr -d :)
write_state schedule "${TZ:-Europe/Moscow} $backup_time"
while :; do
    touch "$control/heartbeat"
    today=$(date '+%Y-%m-%d')
    clock=$(date '+%H%M')
    processed_day=
    if [ -f "$control/daily-date" ]; then
        processed_day=$(cat "$control/daily-date")
    fi
    scheduled=false
    manual=false
    if [ "$processed_day" != "$today" ] && [ "${clock#0}" -ge "${schedule#0}" ]; then
        # На чистой БД первая автокопия должна дождаться миграций приложения.
        if [ -f "$control/last-success" ] || wget -q -Y off -T 3 -O /dev/null http://app:8080/login 2>/dev/null; then
            scheduled=true
        fi
    fi
    if [ -f "$control/request" ]; then manual=true; fi

    if [ "$scheduled" = true ] || [ "$manual" = true ]; then
        if [ "$scheduled" = true ]; then
            make_backup daily
            write_state daily-date "$today"
        else
            make_backup manual
        fi
        if [ "$manual" = true ]; then rm -f -- "$control/request"; fi
        touch "$control/heartbeat"
        rm -f -- "$control/running"
    fi
    sleep 3
done
