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

## Порт на хосте

В `docker-compose.yml` или `docker-compose.pg.yml`:

```yaml
ports:
  - "8080:3000"
```
