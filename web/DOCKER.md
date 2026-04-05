# Деплой в Docker

Образ собирается под **amd64** и **arm64** (Raspberry Pi 4 и др.).

## Быстрый старт (SQLite)

Один контейнер, данные в томе:

```bash
cd web
docker compose up -d
```

Сайт: http://localhost:3000

## С PostgreSQL

Два контейнера (PostgreSQL + приложение):

```bash
cd web
docker compose -f docker-compose.pg.yml up -d
```

Учётные данные БД по умолчанию: пользователь `catalog`, пароль `catalog`, база `catalog`. Для смены задайте в `docker-compose.pg.yml` переменные `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_DB` и подставьте их в `DATABASE_URL` у сервиса `catalog`.

## Сборка на Raspberry Pi 4

На RPi в папке `web`:

```bash
docker compose up -d --build
# или с PostgreSQL:
docker compose -f docker-compose.pg.yml up -d --build
```

Первый запуск может занять несколько минут (сборка better-sqlite3).

## Переменные окружения

| Переменная     | По умолчанию | Описание |
|----------------|--------------|----------|
| `PORT`         | 3000         | Порт HTTP-сервера |
| `DATA_DIR`     | /data        | Каталог для uploads (в контейнере) |
| `DATABASE_URL` | —            | При задании используется PostgreSQL вместо SQLite (например: `postgres://user:pass@host:5432/dbname`) |
| `ADMIN_PASSWORD` | —         | Пароль для входа на страницу `/admin` (cookie-сессия). Без него веб-интерфейс обслуживания недоступен |
| `ADMIN_API_KEY` | —           | Опционально: доступ к `POST /api/maintenance/*` по заголовку `X-Admin-Key` или `Authorization: Bearer …` (скрипты, CI). Сочетается с входом по паролю |

## Исправление `original_name` (старые загрузки)

Новые загрузки сохраняют имя файла в UTF-8 корректно. Уже записанные в БД «битые» имена можно разово поправить скриптом (те же переменные, что у приложения):

```bash
cd web
# просмотр без записи:
node scripts/fix-original-names.mjs --dry-run
# запись:
npm run fix-original-names
```

В Docker (SQLite): смонтируйте том с `catalog.db` и задайте `DATA_DIR`, затем выполните в контейнере `node scripts/fix-original-names.mjs`. Альтернатива без Node: `python3 scripts/fix_original_names_sqlite.py` (только SQLite, см. `--help`). С PostgreSQL задайте `DATABASE_URL` и запустите Node-скрипт там же, где доступна БД.

### VPS (SQLite)

**Переменные** (как у Node-приложения):

| Переменная    | Назначение |
|---------------|------------|
| `DATA_DIR`    | Каталог, где лежит `catalog.db` |
| `CATALOG_DB`  | Полный путь к файлу БД (имеет приоритет над `DATA_DIR`) |

**Без Docker** — на сервере в каталоге `web`:

```bash
chmod +x scripts/run_fix_original_names_vps.sh
DATA_DIR=/path/to/data ./scripts/run_fix_original_names_vps.sh --dry-run
DATA_DIR=/path/to/data ./scripts/run_fix_original_names_vps.sh
```

Или явный путь:

```bash
python3 scripts/fix_original_names_sqlite.py --db /path/to/catalog.db --dry-run
```

**Docker Compose** (после `docker compose up -d`, данные в томе `/data`):

```bash
cd web
docker compose exec catalog python3 /app/scripts/fix_original_names_sqlite.py --data-dir /data --dry-run
docker compose exec catalog python3 /app/scripts/fix_original_names_sqlite.py --data-dir /data
```

Для cron (только итог в лог): добавьте `-q` и при необходимости `PYTHONUTF8=1` (обёртка `run_fix_original_names_vps.sh` выставляет его по умолчанию).

## Порт на хосте

В `docker-compose.yml` или `docker-compose.pg.yml`:

```yaml
ports:
  - "8080:3000"
```
