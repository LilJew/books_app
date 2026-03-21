# Git + Gitea (шпаргалка)

По умолчанию локальный Gitea из `infra/gitea`: **https://localhost:8443/** (см. `GITEA_ROOT_URL` в `.env`).

## Первый раз

1. В Gitea создай репозиторий (пустой или с README).
2. Клон или привязка `origin`:

```bash
git clone https://localhost:8443/ИМЯ_ПОЛЬЗОВАТЕЛЯ/ИМЯ_РЕПО.git

# уже есть папка с проектом:
git remote add origin https://localhost:8443/ИМЯ_ПОЛЬЗОВАТЕЛЯ/ИМЯ_РЕПО.git
```

3. **Сертификат (Caddy internal):** браузер/Git могут ругаться. Варианты: на хосте с Caddy выполнить `caddy trust`; или только если доверяешь сети — `git config http.sslVerify false` (лучше не глобально, а для этого URL/репо).

## Токен для HTTPS

В Gitea: **Settings → Applications → Generate New Token** (права на запись в репозиторий).

При `git push` пароль — это **токен**, логин — пользователь Gitea.

## Обход: `Failed to authenticate user` (push по HTTP/HTTPS)

Часто виноват **старый пароль в кэше** Windows (после смены пароля в Gitea или первой ошибочной попытки).

1. **Токен вместо пароля**  
   Создай **Personal Access Token** в Gitea (см. выше). В запросе логина/пароля: логин = пользователь Gitea, **пароль = токен** (не пароль от аккаунта, если Gitea так настроен).

2. **Сбросить сохранённые учётные данные Windows**  
   **Панель управления → Диспетчер учётных данных → Учётные данные Windows** — удали записи вида `git:https://192.168...` или `gitea` для твоего хоста.  
   Следующий `git push` снова спросит логин и пароль — введи **токен** как пароль.

3. **Через Git Credential Manager (разово «забыть» хост)**  
   В PowerShell из каталога репозитория:

   ```powershell
   echo url=http://192.168.0.173:3000 | git credential reject
   ```

   Подставь свой URL **без** пути к `.git` (схема + хост + порт, как в сообщении об ошибке). Для HTTPS замени `http` на `https`.

4. **Проверь URL `origin`**  
   Должен совпадать с тем, как заходишь в Gitea в браузере (тот же IP/порт и `http` vs `https`):

   ```bash
   git remote -v
   git remote set-url origin http://192.168.0.173:3000/ИМЯ/РЕПО.git
   ```

Если Gitea слушает только HTTPS за прокси — в remote должен быть `https://...`, иначе сервер может отвечать иначе, а авторизация — не та.

## Обычный цикл

```bash
git status
git add -p          # или: git add .
git commit -m "Кратко, что сделано"
git push -u origin main   # первый раз ветки; дальше: git push
```

Если основная ветка `master`, подставь `master` вместо `main`.

## Полезные команды

```bash
git remote -v
git branch -vv
git pull --rebase origin main
```

## Смена URL Gitea

Если менял домен/порт в `.env`, URL клона и `origin` должны совпадать с **`GITEA_ROOT_URL`** и с тем, как открываешь Gitea в браузере (см. `infra/gitea/README.md`).

```bash
git remote set-url origin https://НОВЫЙ_ХОСТ/ПОЛЬЗОВАТЕЛЬ/РЕПО.git
```

## SSH (если настроишь в Gitea)

```bash
git remote set-url origin git@ХОСТ:ПОЛЬЗОВАТЕЛЬ/РЕПО.git
```

Ключ добавляется в Gitea: **Settings → SSH / GPG Keys**.
