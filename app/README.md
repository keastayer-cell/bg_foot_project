# football-stats-app

Backend модуля Football Stats внутри monorepo.

## Что здесь лежит

- Spring Boot backend
- `pom.xml`
- `src/`
- backend resources и Flyway migration

## Локальный запуск

```bash
mvn -f app/pom.xml spring-boot:run
```

## Сборка

```bash
mvn -f app/pom.xml clean package
```

## Где лежат migration

Актуальные runtime-migration:

- `src/main/resources/db/migration`

## Где читать актуальную документацию

Актуальная документация хранится в корневом `README.md` и каталоге `docs/` этого репозитория.

## Что важно помнить

- backend и mailer читают единый корневой `.env`
- секреты и server layout описаны в [руководстве по управлению секретами](../docs/secrets-management.md)
- если меняется API, нужно синхронизировать API Explorer во frontend

### Адрес клиента за reverse proxy

По умолчанию лимит авторизации и журнал сессий используют адрес TCP-соединения. Для nginx укажите в APP_TRUSTED_PROXY_IPS точные IP доверенных узлов через запятую, как их видит backend. В location для API обязательно задайте `proxy_set_header X-Real-IP $remote_addr;`. Закройте внешний доступ к порту backend в обход nginx. Не добавляйте общий адрес NAT, через который возможен прямой доступ к приложению. Не включайте автоматическую обработку forwarded-заголовков в контейнере сервлетов. Старый флаг APP_TRUST_FORWARD_HEADERS больше не используется.
