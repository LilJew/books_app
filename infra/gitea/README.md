# Gitea с HTTPS (Docker)

## Быстрый старт

```bash
cd infra/gitea
copy .env.example .env
docker compose up -d
```

Открой в браузере URL из `GITEA_ROOT_URL` в `.env` (по умолчанию **https://localhost:8443/**). Первый заход — мастер установки Gitea.

- Порты по умолчанию: **8443** → HTTPS (чтобы не конфликтовать с другим софтом на `:443`), **8080** → HTTP у Caddy.
- Сертификат выдаёт **Caddy** (`tls internal`), браузер может показать предупреждение — для локалки это ожидаемо.

### Доверие сертификату (по желанию)

Чтобы не отключать проверку в Git: на хосте с установленным Caddy можно один раз выполнить `caddy trust` (импорт локального CA). Или в отдельном репозитории: `git config http.sslVerify false` (только если доверяешь сети).

### Свой домен или порт 443

1. В **`.env`**: `GITEA_DOMAIN`, `GITEA_ROOT_URL` (со слэшем в конце), `GITEA_HTTPS_PORT=443`.
2. В **`Caddyfile`**: замени первую строку блока на тот же хост, например `git.home.arpa {` (несколько имён через запятую в одной строке можно: `host1, host2 {`).

`GITEA__server__ROOT_URL` и имя в Caddy должны совпадать с тем, как ты реально открываешь сайт.

### Полезные команды

```bash
docker compose logs -f gitea
docker compose down
```

Данные Gitea: volume `gitea-data`. Данные Caddy (в т.ч. внутренний CA): `caddy-data`.

---

## Без Docker: свой PEM и `app.ini`

### 1. Сертификат (self-signed)

```bash
openssl req -x509 -newkey rsa:4096 -keyout gitea-key.pem -out gitea-cert.pem -days 3650 -nodes \
  -subj "/O=local-gitea/CN=localhost" \
  -addext "subjectAltName=DNS:localhost,DNS:gitea.local,IP:127.0.0.1"
```

### 2. Встроенный HTTPS в Gitea

```ini
[server]
PROTOCOL         = https
DOMAIN           = localhost
HTTP_PORT        = 3000
ROOT_URL         = https://localhost:3000/
CERT_FILE        = C:/gitea/custom/ssl/gitea-cert.pem
KEY_FILE         = C:/gitea/custom/ssl/gitea-key.pem
```

### 3. Git и self-signed

См. выше: доверенный CA или `http.sslVerify false` только для локальной сети.

### 4. Свой reverse proxy

См. [Reverse proxies (Gitea)](https://docs.gitea.com/administration/reverse-proxies).
