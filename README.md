# Футбол Богородск

Сайт любительской футбольной лиги Богородска. Болельщики следят за матчами, таблицами и Кубком. Представители команд подают заявки и оформляют трансферы, судьи ведут протоколы, организаторы управляют турнирами.

| Каталог | Назначение |
| --- | --- |
| `app/` | API и правила лиги на Java 21 и Spring Boot 3. Миграции PostgreSQL выполняет Flyway |
| `web/` | Интерфейс «Трибуна» на Vue 3 и Vite |
| `mailer/` | Обработка очереди почтовых уведомлений |
| `ops/`, `scripts/` | Настройка окружений, проверки, резервное копирование и деплой |

## Быстрый старт с Docker

Нужны Docker 24+, Compose 2.20+ и GNU Make. Все команды выполняйте из корня репозитория.

1. Создайте файл локальных настроек. Ключ `-n` сохраняет существующий файл.

   ```bash
   cp -n .env.example .env
   ```

2. В `.env` задайте `DB_PASSWORD` и случайный `JWT_SECRET` длиной не менее 32 байт. Оставьте `MAILER_TRANSPORT_TYPE=log`, чтобы при разработке письма не уходили реальным адресатам.
3. Запустите PostgreSQL 16, API, mailer и интерфейс. При первом запуске Compose создаст базу, а API применит миграции.

   ```bash
   make up
   make smoke
   ```

Откройте [сайт](http://127.0.0.1:5173). [Проверка API](http://127.0.0.1:8080/api/health) должна вернуть `status` со значением `UP`. Порт PostgreSQL на хосте по умолчанию — `5433`.

| Задача | Команда |
| --- | --- |
| Посмотреть состояние контейнеров | `make ps` |
| Открыть логи API | `make logs s=backend` |
| Остановить стек с сохранением данных | `make down` |

Если база не стартует, см. [диагностику PostgreSQL](docs/operations.md#если-postgresql-не-запускается).

## Запуск без Docker

Нужны Java 21, Maven 3.9+, Node.js 20+, npm и PostgreSQL 15+. Подготовьте `.env` как выше.
Создайте базу и пользователя с правами на схемы `public`, `work` и `mailer`. Сверьте значения `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_HOST` и `DB_PORT` с локальным PostgreSQL.

Проверьте подключение и запустите API. Для стандартного порта используйте следующие команды.

```bash
pg_isready -h 127.0.0.1 -p 5432
mvn -f app/pom.xml spring-boot:run
```

После запуска API откройте второй терминал для интерфейса. Все значения `VITE_*` доступны браузеру, поэтому храните в них только публичные настройки.

```bash
cp -n web/.env.example web/.env.local
npm --prefix web ci
npm --prefix web run dev -- --host 127.0.0.1
```

Для проверки почтовой очереди в третьем терминале выполните `mvn -f mailer/pom.xml spring-boot:run`. В режиме `log` письмо со ссылкой восстановления пароля в почтовый ящик не придёт.

### Тестовая лига

Для локального профиля `local` включите `DEMO_TOOLS_ENABLED=true` в `.env`. Compose передаст флаг в интерфейс автоматически. При запуске Vite на хосте также задайте `VITE_DEMO_TOOLS_ENABLED=true` в `web/.env.local`.
После перезапуска раздел «Админ-панель → Тестовая лига» доступен роли `SUPER_ADMIN`. Генератор использует текущую базу. Удаление демо-сезона затрагивает и вручную добавленные в него данные.

## Проверки

Для локальных правок выбирайте тесты затронутых компонентов. Перед релизом выполните полную проверку.

```bash
mvn -f app/pom.xml clean verify
mvn -f mailer/pom.xml clean verify
npm --prefix web ci
npm --prefix web run lint
npm --prefix web test
npm --prefix web run build
```

Для браузерных тестов установите Chromium и WebKit. Флаг `--project=desktop-chromium` ограничивает запуск десктопом.

```bash
(cd web && npx playwright install chromium webkit)
npm --prefix web run test:e2e -- --project=desktop-chromium
```

Памятки и вопросы на странице [«Справка»](http://127.0.0.1:5173/help) формируются из разделов руководства с пометками `guide` и `faq`. Сохраняйте идентификаторы вопросов при правке текста, чтобы ранее отправленные ссылки продолжали работать. Команда `make product-guide` обновляет PDF и `web/src/data/guideHelp.json`. Для сборки используйте отдельное окружение Python.

```bash
python3 -m venv /tmp/bg-product-guide-venv
/tmp/bg-product-guide-venv/bin/pip install -r scripts/product-guide-requirements.txt
make product-guide GUIDE_PYTHON=/tmp/bg-product-guide-venv/bin/python
make product-guide-check GUIDE_PYTHON=/tmp/bg-product-guide-venv/bin/python
```

## Ветки и деплой

Изменения проходят через `dev → test → prod`. Push в `dev` запускает CI, push в `test` запускает проверки и автоматическую выкладку на тестовый сервер. Порядок деплоя и восстановления описан в [инструкции по эксплуатации](docs/operations.md).

## Документация

- [Руководство по продукту](docs/Руководство-по-продукту.md) и [версия для печати](docs/Руководство-по-продукту.pdf)
- [План развития](docs/План-развития-продукта.md)
- [Управление секретами](docs/secrets-management.md)
- [Визуальная система «Трибуна»](DESIGN.md)

В старых редакциях руководства и плана упоминаются архивные материалы. В истории Git доступны [уведомления](https://github.com/keastayer-cell/bg_foot_project/blob/577f298dccd53da7836125f827ef9a094bacd83e/docs/notifications.md), [каталог событий](https://github.com/keastayer-cell/bg_foot_project/blob/577f298dccd53da7836125f827ef9a094bacd83e/docs/notification-events.md) и [предложение о деактивации аккаунта](https://github.com/keastayer-cell/bg_foot_project/blob/577f298dccd53da7836125f827ef9a094bacd83e/docs/Деактивация-аккаунта.md).
