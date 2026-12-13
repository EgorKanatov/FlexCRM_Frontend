# Чек-лист API для FlexCRM

Актуальная сверка реализации с OpenAPI и приоритеты правок находятся в [BACKEND_FIX_CHECKLIST.md](BACKEND_FIX_CHECKLIST.md). Ниже сохранён первоначальный список до локального подключения. Указания про Pinggy и отсутствие HTTP-клиента устарели.

Проверено по коду Chupssss/FlexCRM-Backend, ветка develop, коммит 9724e49.
Список ниже относится к зарегистрированным маршрутам internal/routers/router.go.
Предлагаемые маршруты нужно согласовать с backend-командой.

## Отсутствующие возможности

- [ ] Текущий пользователь — GET /api/me с id (UUID), company_id, email, first_name, last_name, role. Login/register сейчас устанавливают HttpOnly cookies и возвращают пустой ответ. /api/general содержит имя и роль, но не ID пользователя.
- [ ] Список задач — GET /api/tasks. Поля id, title, description, due_at, priority, status, assignee_id, assignee_name, created_at, updated_at.
- [ ] Ограничение задач на сервере. EMPLOYEE получает только свои задачи. ADMIN/MANAGER получают задачи своей компании.
- [ ] Создание и назначение задачи — POST /api/tasks для ADMIN/MANAGER.
- [ ] Обновление задачи — PATCH /api/tasks/{id}. Сотрудник меняет только статус своей задачи. Назначение, срок и приоритет доступны руководителям.
- [ ] Удаление задачи — DELETE /api/tasks/{id} для ADMIN/MANAGER.
- [ ] Статусы задач — согласовать NEW, IN_PROGRESS, BLOCKED, DONE и допустимые переходы. Для BLOCKED желательно поле причины.
- [ ] Создание сделки — POST /api/deals. Нужны title, client_id, responsible_user_id, pipeline_id, stage_id, amount, description, expected_close_at.
- [ ] Создание/изменение/удаление стадий и воронок. Сейчас доступны только GET /api/v1/pipelines/options и GET /api/v1/pipelines/{id}/stages.
- [ ] Настройки профиля текущего пользователя — имя и email. PATCH /api/users/{id} позволяет менять firstName, lastName, role, isActive, но не email.
- [ ] Заметки клиента — отдельные маршруты, если заметки должны отличаться от комментариев. Комментарии уже поддерживаются.
- [ ] Источник клиента — поле source отсутствует в модели ClientInput.
- [ ] Уточнить должность клиента. description используется для описания клиента, position существует у контактного лица.

## Существующие операции, которые нужно учесть при интеграции

- Авторизация POST /api/login, /api/register, /api/logout, /api/refresh через cookies.
- Клиенты GET/POST /api/clients, GET/PUT/DELETE /api/clients/{id}.
- Контакты, комментарии и теги клиента имеют отдельные маршруты.
- Сотрудники GET/POST /api/users, GET/PATCH /api/users/{id}. Удаление сотрудника можно реализовать деактивацией isActive=false.
- Сделки GET /api/deals, PATCH /api/deals/{id}, PATCH /api/deals/{id}/stage, DELETE /api/deals/{id}.
- Дашборд GET /api/general. Вложенные задачи содержат только title и due_at.

## Условия подключения

- [ ] Сообщить рабочий URL API. В frontend-прокси пока записан старый временный Pinggy URL, его актуальность не подтверждена.
- [ ] Сохранить UUID без обрезания и преобразования в Long. Текущий frontend использует Long, для реальных серверных записей требуется адаптация идентификаторов.
- [ ] Нормализовать JSON сотрудников. /api/users сейчас отдаёт Go-названия ID, First_Name, Last_Name, Role, Is_active, остальные API используют snake_case.
- [ ] Проверить права на серверных обработчиках. Скрытие вкладок на фронте само по себе не ограничивает API.
- [ ] Подключить refresh с повтором исходного запроса один раз после успешного обновления cookies.

## Текущее состояние фронта

Создание сделок и добавление стадий показываются недоступными с пояснением.
Задачи явно обозначены как локальный демо-режим.
Сетевой клиент ещё не подключён. Другие страницы также пока используют локальные данные.
