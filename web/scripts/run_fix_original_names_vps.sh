#!/usr/bin/env bash
# Запуск на VPS: из каталога web или с любого пути.
# Примеры:
#   DATA_DIR=/data ./scripts/run_fix_original_names_vps.sh --dry-run
#   ./scripts/run_fix_original_names_vps.sh --data-dir /var/lib/catalog --dry-run
#   CATALOG_DB=/data/catalog.db ./scripts/run_fix_original_names_vps.sh -q

set -euo pipefail

WEB_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export PYTHONUTF8="${PYTHONUTF8:-1}"

exec python3 "$WEB_ROOT/scripts/fix_original_names_sqlite.py" "$@"
