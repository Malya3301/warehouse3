#!/usr/bin/env bash
# Общие настройки для скриптов deploy/. Подключается через `source`.
# Не запускается напрямую.

set -euo pipefail

# Каталог проекта (родитель каталога deploy) — чтобы работали и ./deploy/x.sh, и cd deploy && ./x.sh.
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

# SSH-псевдоним сервера (из ~/.ssh/config) и каталог развёртывания на нём.
SERVER="${WAREHOUSE_SERVER:-warehouse}"
REMOTE_DIR="${WAREHOUSE_REMOTE_DIR:-/opt/warehouse}"

# Имена контейнеров/сервисов и тома (project name из docker-compose.yml: warehouse).
APP_SERVICE="app"
DB_SERVICE="db"
PROJECT_NAME="${WAREHOUSE_PROJECT_NAME:-warehouse}"

# Файлы compose: базовый (готовые образы) + сборка образа приложения.
COMPOSE_FILES=(-f docker-compose.yml -f docker-compose.build.yml)

# Каталог резервных копий. На сервере — рядом с compose-файлами, внутри смонтированного ./
backups_dir() {
    echo "${WAREHOUSE_BACKUPS_DIR:-$REMOTE_DIR/backups}"
}

require_cmd() {
    if ! command -v "$1" >/dev/null 2>&1; then
        echo "Ошибка: не найдена команда '$1'. Установите её и повторите." >&2
        exit 1
    fi
}
