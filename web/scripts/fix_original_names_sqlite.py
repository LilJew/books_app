#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Исправляет original_name в SQLite после старых загрузок (UTF-8 прочитан как Latin-1).

Локально (Windows/Linux):
  python3 scripts/fix_original_names_sqlite.py --dry-run
  python3 scripts/fix_original_names_sqlite.py --db /path/to/catalog.db

VPS без Docker (каталог приложения = web):
  export DATA_DIR=/var/lib/audiobooks   # где лежит catalog.db
  ./scripts/run_fix_original_names_vps.sh --dry-run

VPS + Docker (SQLite, том /data):
  docker compose exec catalog python3 /app/scripts/fix_original_names_sqlite.py --data-dir /data --dry-run

Приоритет пути к БД: --db → CATALOG_DB → (--data-dir или DATA_DIR)/catalog.db → web/catalog.db

Зависимости: только стандартная библиотека (sqlite3).
"""

from __future__ import annotations

import argparse
import os
import re
import sqlite3
import sys
import unicodedata
from pathlib import Path

# Таблицы в порядке обхода
TABLES = ("book_files", "book_text_files", "book_texts")

CYRILLIC_RE = re.compile(r"[\u0400-\u04FF]")
MOJIBAKE_MARKERS_RE = re.compile(r"[ÐÑ]")
NON_ASCII_RE = re.compile(r"[^\x00-\x7F]")


def _script_dir() -> Path:
    return Path(__file__).resolve().parent


def _web_root() -> Path:
    return _script_dir().parent


def configure_utf8_stdio() -> None:
    """На VPS (Linux) вывод в UTF-8, чтобы кириллица не ломалась в SSH/cron."""
    if sys.platform == "win32":
        return
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", errors="replace")
        except (AttributeError, OSError, ValueError):
            pass


def resolve_db_path(args: argparse.Namespace) -> Path:
    if getattr(args, "db", None):
        return Path(args.db).expanduser().resolve()
    env_db = os.environ.get("CATALOG_DB", "").strip()
    if env_db:
        return Path(env_db).expanduser().resolve()
    data_dir = getattr(args, "data_dir", None)
    if data_dir is not None:
        return Path(data_dir).expanduser().resolve() / "catalog.db"
    env_data = os.environ.get("DATA_DIR", "").strip()
    if env_data:
        return Path(env_data).expanduser().resolve() / "catalog.db"
    return (_web_root() / "catalog.db").resolve()


def _string_to_latin1_bytes_like_node(s: str) -> bytes:
    """Как Buffer.from(s, 'latin1') в Node: байт = код символа, если >255 — '?'."""
    out = bytearray()
    for ch in s:
        o = ord(ch)
        out.append(o if o < 256 else 0x3F)
    return bytes(out)


def decode_from_latin1_utf8_mojibake(original: str | None) -> str | None:
    if original is None or original == "":
        return None
    base = os.path.basename(original.replace("\0", ""))
    try:
        raw = _string_to_latin1_bytes_like_node(base)
        decoded = raw.decode("utf8", errors="replace")
        decoded = unicodedata.normalize("NFC", decoded).strip()[:500]
        return decoded if decoded else None
    except Exception:
        return None


def try_fix_stored_original_name(original: str | None) -> str | None:
    """Обновляем только если похоже на типичную поломку кодировки."""
    if original is None or original == "":
        return None
    orig = str(original)
    orig_has_cyr = bool(CYRILLIC_RE.search(orig))
    looks_mojibake = bool(MOJIBAKE_MARKERS_RE.search(orig)) or (
        bool(NON_ASCII_RE.search(orig)) and not orig_has_cyr
    )
    if orig_has_cyr and not MOJIBAKE_MARKERS_RE.search(orig):
        return None

    decoded = decode_from_latin1_utf8_mojibake(orig)
    if not decoded or decoded == orig:
        return None

    dec_has_cyr = bool(CYRILLIC_RE.search(decoded))
    if dec_has_cyr:
        return decoded
    if looks_mojibake and not MOJIBAKE_MARKERS_RE.search(decoded):
        return decoded
    return None


def _preview(s: str, n: int = 60) -> str:
    return s[:n] + ("…" if len(s) > n else "")


def run(db_path: Path, dry_run: bool, quiet: bool) -> int:
    if not db_path.is_file():
        raise FileNotFoundError(str(db_path))

    if not quiet:
        print(f"БД: {db_path}{' (dry-run)' if dry_run else ''}", flush=True)

    conn = sqlite3.connect(str(db_path))
    conn.row_factory = sqlite3.Row
    updated = 0
    try:
        for table in TABLES:
            try:
                cur = conn.execute(
                    f"SELECT id, original_name FROM {table} "
                    "WHERE original_name IS NOT NULL AND original_name != ''"
                )
                rows = cur.fetchall()
            except sqlite3.OperationalError:
                continue

            for row in rows:
                oid = row["id"]
                name = row["original_name"]
                fixed = try_fix_stored_original_name(name)
                if fixed is None:
                    continue
                if not quiet:
                    print(f"[{table}#{oid}] {_preview(name)} → {_preview(fixed)}", flush=True)
                if not dry_run:
                    conn.execute(
                        f"UPDATE {table} SET original_name = ? WHERE id = ?",
                        (fixed, oid),
                    )
                updated += 1

        if not dry_run:
            conn.commit()
    finally:
        conn.close()

    return updated


def main() -> int:
    # Для дочерних процессов / единообразия с обёрткой run_fix_original_names_vps.sh
    os.environ.setdefault("PYTHONUTF8", "1")
    configure_utf8_stdio()

    parser = argparse.ArgumentParser(
        description="Исправить original_name в SQLite (mojibake -> UTF-8). Удобно для VPS."
    )
    parser.add_argument("--db", type=Path, help="Полный путь к catalog.db")
    parser.add_argument(
        "--data-dir",
        type=Path,
        metavar="DIR",
        help="Каталог с catalog.db (как DATA_DIR у приложения)",
    )
    parser.add_argument("--dry-run", action="store_true", help="Только показать изменения, без записи")
    parser.add_argument(
        "-q",
        "--quiet",
        action="store_true",
        help="Только итоговая строка (удобно для cron)",
    )
    args = parser.parse_args()

    db_path = resolve_db_path(args)

    try:
        n = run(db_path, args.dry_run, args.quiet)
    except FileNotFoundError as e:
        print(f"Файл не найден: {e}", file=sys.stderr, flush=True)
        print(
            "Укажите путь: --db /path/to/catalog.db или --data-dir DIR или переменные "
            "CATALOG_DB / DATA_DIR.",
            file=sys.stderr,
            flush=True,
        )
        return 1
    except sqlite3.Error as e:
        print(f"Ошибка SQLite: {e}", file=sys.stderr, flush=True)
        return 1

    label = "Будет обновлено" if args.dry_run else "Обновлено"
    print(f"{label} записей: {n}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
