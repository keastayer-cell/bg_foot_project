# Эксплуатация BG Foot

## CI

`.github/workflows/ci.yml` запускается для pull request в `dev`, `test`, `prod` и для push в `dev`.

Актуальная модель веток: `dev -> test -> prod`.

- `dev` — разработка и обязательный CI;
- `test` — автоматически разворачиваемая версия тестового окружения;
- `prod` — история принятых production-релизов.

Ветка `main` не используется, поскольку в этой модели она дублировала бы назначение `prod`.

Проверяются:

- backend tests/package на Java 21;
- mailer tests/package на Java 21;
- frontend ESLint, Vitest и production build на Node.js 20;
- последовательность Flyway-файлов и append-only история миграций;
- реальное применение всех Flyway migrations на чистом PostgreSQL 16;
- синтаксис и изолированные тесты эксплуатационных shell-скриптов.

Опубликованные `V*.sql` не редактируются. Исправление структуры всегда оформляется новой миграцией с очередным номером.

## Test deploy

Push в `test` запускает `.github/workflows/deploy-test.yml`.

До изменения runtime workflow:

1. повторно выполняет tests/lint/build;
2. проверяет структуру Flyway migrations;
3. собирает release с backend, mailer и frontend;
4. на сервере создаёт PostgreSQL backup;
5. сохраняет предыдущие jars и frontend;
6. устанавливает политику journald/logrotate;
7. перезапускает backend, который применяет Flyway migrations;
8. перезапускает mailer и проверяет backend/frontend/mailer.

Test-сервер должен содержать:

- `/etc/bg-foot/test/common.env`, `app.env`, `mailer.env`;
- systemd units `football-stats-app@test` и `football-stats-mailer@test`;
- Nginx, обслуживающий `/var/www/football-stats-web`;
- PostgreSQL client tools (`pg_dump`, `pg_restore`);
- каталоги `/opt/football-stats-app`, `/opt/football-stats-mailer`, `/var/backups/bg-foot`.

При провале smoke-check deploy автоматически возвращает предыдущие jars и frontend. Flyway migrations остаются применёнными: они должны быть backward-compatible с предыдущим backend.

В deploy log печатаются:

- каталог предыдущих runtime-артефактов;
- путь к backup БД;
- release SHA.

Database restore не запускается автоматически. Это отдельная аварийная операция.
Runtime-копии старше 30 дней и database backup старше заданного retention удаляются автоматически.

## Ограниченный доступ автодеплоя test

GitHub Environment `test` хранит SSH secrets и `PUBLIC_BASE_URL`. Для доступа по IP используется `http://<server-ip>`.

- Пользователь: `bgfootdeploy`; отдельный ключ с `restrict`, без общего sudo.
- Upload: `/var/lib/bg-foot-upload/<sha>/release`.
- Установка: `sudo -n /usr/local/sbin/bg-foot-deploy <sha>`. Код: `ops/deploy/bg-foot-deploy.py`; установленная копия принадлежит root и недоступна deploy-пользователю для записи.
- Root-owned политика: `/usr/local/lib/bg-foot-deploy` — deployment scripts и каталоги `ops/systemd`, `ops/journald`, `ops/logrotate`. Изменения политики устанавливает владелец сервера.
- Backend: `127.0.0.1:18080`, mailer: `127.0.0.1:18090`. Nginx по IP отдаёт football frontend и проксирует `/api/` на 18080; другие virtual hosts сохраняются.
- Runtime и база test изолированы: `/etc/bg-foot/test`, `football_test`. JVM ограничены серверным `JAVA_TOOL_OPTIONS`.
- Для HTTP задаётся `AUTH_REFRESH_COOKIE_SECURE=false`. При переходе на HTTPS установить `true`, обновить `APP_PUBLIC_WEB_URL` и `PUBLIC_BASE_URL`.

Установщик принимает только app.jar, mailer.jar, web-dist.tgz и git-sha. Скрипты из upload не выполняются с правами root. В sudoers разрешён только фиксированный установщик с одним полным Git SHA. Проверки: `python3 scripts/test-deploy-wrapper.py`.

Перед первоначальным восстановлением локальной базы снимается custom-format dump PostgreSQL той же основной версии. Архив хранится в приватном backup-каталоге сервера. Перенос не перезаписывает другую базу; количества строк сравниваются до запуска приложения. Почтовая очередь проверяется до запуска mailer.

## Smoke-check

Публичная проверка:

```bash
bash scripts/smoke-check.sh \
  --base-url https://test.example.ru \
  --retries 15
```

Локальная проверка на сервере с mailer:

```bash
bash scripts/smoke-check.sh \
  --base-url http://127.0.0.1 \
  --mailer-url http://127.0.0.1:8090
```

Скрипт проверяет `/api/health`, frontend `/` и, если передан mailer URL, `/actuator/health/readiness`.

## Backup

Ручной backup одинаков для test и production; среда указывается явно:

```bash
DB_HOST=127.0.0.1 \
DB_PORT=5432 \
DB_NAME=football_db \
DB_USER=football_app \
DB_PASSWORD='set-in-secret-storage' \
bash scripts/db-backup.sh --env test
```

Backup создаётся в custom format, получает SHA-256 checksum и права согласно `umask 077`. По умолчанию файлы хранятся 14 дней в `/var/backups/bg-foot/<env>`.

Для ежедневного запуска подготовьте `/etc/bg-foot/test/common.env` и/или `/etc/bg-foot/prod/common.env`:

```dotenv
DB_HOST=127.0.0.1
DB_PORT=5432
DB_NAME=football_db
DB_SCHEMA=work
DB_USER=football_app
DB_PASSWORD=replace-with-secret
BACKUP_DIR=/var/backups/bg-foot
BACKUP_RETENTION_DAYS=14
```

Файл должен принадлежать root и иметь mode `0600`. Он является тем же `common.env`, который читают backend и mailer. Затем из checkout:

```bash
sudo bash scripts/install-backup-policy.sh
systemctl list-timers 'bg-foot-db-backup@*'
```

Таймер запускается ежедневно с random delay. Наличие файла и checksum нужно мониторить отдельно; backup считается проверенным только после пробного restore в изолированную БД.

## Restore

Restore заменяет существующие объекты и требует downtime. Сначала остановите backend и mailer, затем укажите среду дважды:

```bash
sudo systemctl stop football-stats-app@test football-stats-mailer@test

DB_HOST=127.0.0.1 \
DB_PORT=5432 \
DB_NAME=football_db \
DB_USER=football_app \
DB_PASSWORD='set-in-secret-storage' \
bash scripts/db-restore.sh \
  --env test \
  --backup /var/backups/bg-foot/test/football_db_YYYYMMDDTHHMMSSZ.dump \
  --confirm-env test \
  --yes
```

Production дополнительно требует `ALLOW_PRODUCTION_RESTORE=yes`. После restore запустите сервисы и выполните smoke-check.

## Логи

Установка политики:

```bash
sudo bash scripts/install-logging-policy.sh
```

Она задаёт:

- journald: максимум `500M` persistent и `100M` runtime, retention 14 дней, compression;
- rate limit отдельно для backend и mailer;
- fallback Nginx rotation ежедневно, не более 14 архивов, немедленную ротацию при `50M`;
- вывод Java-сервисов только в journald.

Если сервер уже содержит системную Nginx logrotate policy для `/var/log/nginx/access.log`, установщик сохраняет её, чтобы не создавать дублирующее правило, и проверяет её синтаксис. Репозиторная policy используется как fallback.

Профили backend `test` и `prod` держат Hibernate SQL/bind logging на уровне `WARN`. Необработанные backend-ошибки фиксируются по request ID и типу исключения без exception message/stack. Mailer log transport не пишет тело письма, полный email или reset-token. Секреты хранятся только в env-файлах с mode `0600`; shell-скрипты не используют `set -x` и не выводят значения DB/SMTP/JWT credentials.

Диагностика с ограниченным объёмом:

```bash
journalctl -u football-stats-app@test --since '-30 min' -n 300 --no-pager
journalctl -u football-stats-mailer@test --since '-30 min' -n 300 --no-pager
journalctl --disk-usage
```

## Если PostgreSQL не запускается

Сначала определите, где работает локальная база. В Docker Compose порт хоста по умолчанию — `5433`. Для сервиса на хосте — `5432`. Проверьте `DB_HOST_PORT` и `DB_PORT` в локальном `.env`.

### Docker Compose

Выполните из корня проекта.

```bash
make ps
docker compose logs --tail 100 postgres
docker compose exec postgres sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

Если контейнер остановлен, запустите его командой `make db`. Ответ `accepting connections` означает готовность PostgreSQL. Если база готова, а приложение не подключается, проверьте адрес, порт и учётные данные приложения. Параметры инициализации нового тома не меняют пароль в существующем томе.

### macOS и Homebrew

Пример для PostgreSQL 17. Для другой версии подставьте имя установленной формулы из `brew services list`.

```bash
brew services list
tail -n 100 "$(brew --prefix)/var/log/postgresql@17.log"
pg_isready -h 127.0.0.1 -p 5432
```

Если служба остановлена, выполните `brew services start postgresql@17`. При ошибке `lock file "postmaster.pid" already exists` сверьте каталог данных с журналом и проверьте процесс.

```bash
data_dir="$(brew --prefix)/var/postgresql@17"
"$(brew --prefix postgresql@17)/bin/pg_ctl" -D "$data_dir" status
head -n 1 "$data_dir/postmaster.pid"
ps -p "$(head -n 1 "$data_dir/postmaster.pid")" -o pid=,comm=,args=
```

Если процесс PostgreSQL работает или каталог данных неизвестен, оставьте файл на месте. Только после подтверждения, что экземпляр остановлен и файл остался после аварии, сохраните его под отдельным именем и запустите службу.

```bash
mv -n "$data_dir/postmaster.pid" "$data_dir/postmaster.pid.stale.$(date +%s)"
brew services start postgresql@17
pg_isready -h 127.0.0.1 -p 5432
```
