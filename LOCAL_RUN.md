# Локальный запуск FlexCRM

Фронтенд работает на http://localhost:8080, бэкенд на http://127.0.0.1:8081.
Прокси фронтенда направляет запросы `/api` на локальный бэкенд.

Используйте PostgreSQL и примените миграции из `backend/migrations` по порядку.
Подключение к PostgreSQL и JWT задаются в локальном `backend/.env`.

Запуск локального бэкенда с тестовой оплатой:

```sh
cd backend
BASE_URL=127.0.0.1:8081 APP_ENV=local BILLING_TEST_PAYMENTS=true go run ./cmd
```

Запуск фронтенда из корня проекта:

```sh
./gradlew jsBrowserDevelopmentRun
```

Проверка прокси: http://localhost:8080/api/health возвращает `OK`.
Для проверки создайте компанию, войдите под её администратором и откройте «Подписка».
Пробный период и тестовые покупки сохраняются в локальной БД.
Контракт API находится в `backend/docs/openapi.yaml`.
