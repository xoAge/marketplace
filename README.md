# Marketplace: учебный маркетплейс с платежами

[![CI](https://github.com/xoAge/marketplace/actions/workflows/ci.yml/badge.svg)](https://github.com/xoAge/marketplace/actions/workflows/ci.yml)

Монорепозиторий из трёх сервисов: **payment-service**, inventory-service и order-service.
Заказ проходит через сагу с оркестрацией: резерв товара, оплата, подтверждение. 
На каждом шаге есть компенсация.

| Этап | Статус |
|---|---|
| 1. payment-service: кошельки, ledger, идемпотентность, тесты на гонки | готов |
| 2. inventory-service: резервы товара | готов |
| 3. order-service и Saga с компенсациями | готов |
| 4. Keycloak (OAuth2/OIDC) | в процессе |
| 5. OpenTelemetry | в процессе |
| 6. k6 и оптимизация SQL | в процессе |

## Стек
Java 21, Spring Boot 4.2, Spring MVC, Spring Data JPA, 
Spring for Apache Kafka, PostgreSQL 17, Flyway,
Apache Kafka (KRaft), JUnit 5, AssertJ, MockMvc, Testcontainers, 
Docker Compose, Maven (monorepo).

---

## Инфраструктура и порты

Compose-файл лежит в `infra/docker-compose.yml`, имя проекта Compose `infra`.

| Сервис | Порт хоста | Том |
|---|---:|---|
| payment-db (PostgreSQL 17) | 5433 | `infra_payment-db-data` |
| inventory-db (PostgreSQL 17) | 5434 | `infra_inventory-db-data` |
| order-db (PostgreSQL 17) | 5435 | `infra_order-db-data` |
| kafka (`apache/kafka:3.9.0`, KRaft, один брокер) | 9092 | `infra_kafka-data` |

HTTP-порты: payment 8080, inventory 8081, order 8082.
У каждого сервиса своя БД, внешних ключей между сервисами нет.

```bash
docker compose -f infra/docker-compose.yml up -d
docker compose -f infra/docker-compose.yml ps   # healthy
```

---

# 1. payment-service

## Что умеет
- Кошельки и системный счёт (внешний мир) для пополнений.
- **Двойная запись:** любая операция это перевод с двумя проводками (DEBIT и CREDIT).
  Сумма всех балансов в системе всегда равна 0.
- Пополнение, перевод, история проводок с keyset-пагинацией.
- **Идемпотентность** через заголовок `Idempotency-Key`.
- Ошибки в формате ProblemDetail (поле `code`).
- **Участник саги** принимает команды `CHARGE_PAYMENT` и `REFUND_PAYMENT` из Kafka,
отвечает `PAYMENT_CHARGED`, `PAYMENT_FAILED`, `PAYMENT_REFUNDED`.

## API
| Метод и путь | Назначение |
|---|---|
| `POST /api/v1/accounts` | создать кошелёк |
| `GET /api/v1/accounts/{id}` | счёт и баланс |
| `POST /api/v1/accounts/{id}/topups` | пополнение (нужен `Idempotency-Key`) |
| `POST /api/v1/transfers` | перевод (нужен `Idempotency-Key`) |
| `GET /api/v1/accounts/{id}/entries?limit=&before=` | история проводок |

Пример перевода:
```bash
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Idempotency-Key: 9c7e0d52-1b5a-4c0e-8f6d-2a3b4c5d6e7f" \
  -H "Content-Type: application/json" \
  -d '{"fromAccountId":"...","toAccountId":"...","amount":"120.50","reference":"order-1001"}'
```
Ошибка (недостаточно средств):
```json
{
  "type": "urn:problem:insufficient-funds",
  "title": "Недостаточно средств",
  "status": 422,
  "detail": "На счёте ... доступно 30.00, требуется 120.50",
  "instance": "/api/v1/transfers",
  "code": "INSUFFICIENT_FUNDS"
}
```

## Ключевые решения (на данный момент)

### 1. Деньги и схема
- `NUMERIC(19,2)` и `BigDecimal`. Сумма в JSON строкой, чтобы клиенты не теряли точность.
- `CHECK (balance >= 0)` для кошельков, `CHECK (amount > 0)`, запрет перевода самому себе.
- `ledger_entries` только добавляется: триггер запрещает `UPDATE` и `DELETE`.
- `UNIQUE (transfer_id, direction)`: в одном переводе ровно одна дебетовая и одна кредитовая проводка.

### 2. Баланс: проводки плюс кэш
`accounts.balance` это денормализованный кэш, который
обновляется **в той же транзакции** под блокировкой строки. Правильность проверяется сверкой
`balance = ΣCREDIT − ΣDEBIT` после каждого теста.

### 3. Конкурентность
| Подход | Решение |
|---|---|
| Оптимистичная блокировка (`@Version`) | оставлена как вторая линия защиты |
| `SELECT ... FOR UPDATE` | **основной механизм** |
| `CHECK` в БД | третья линия защиты |

Счета блокируются **по возрастанию id**, независимо от направления перевода.
Так встречные переводы A в B и B в A не могут заблокировать друг друга.

### 4. Идемпотентность HTTP
- `INSERT ... ON CONFLICT DO NOTHING` по первичному ключу `(scope, key)` в **той же транзакции**, что и перевод.
- Тот же ключ и то же тело: возвращается сохранённый ответ (заголовок `Idempotent-Replayed: true`).
- Тот же ключ и другое тело: `422 IDEMPOTENCY_KEY_REUSED`. 
Тело сравнивается по SHA-256 канонической строки, а не сырого JSON.
- Параллельные дубликаты: второй ждёт на индексе до коммита первого, потом получает его результат.
- Бизнес-ошибка откатывает транзакцию вместе с ключом, поэтому повтор после пополнения пройдёт.

---

### 5. Участие в саге
- Таблица `order_payments` (миграция `V5__saga`): `order_id UNIQUE`, статусы `CHARGED`, `FAILED`, `REFUNDED`.
Для команд саги ключа `Idempotency-Key` нет, поэтому идемпотентность держится на `order_id`:
`INSERT ... ON CONFLICT DO NOTHING`. 
Повторная команда находит строку и отвечает по ней, деньги второй раз не двигаются.
- Списание это обычный `transfer` со счёта плательщика на счёт продавца.
Продавец это кошелёк (`WALLET`), его id задаётся настройкой `payment.saga.merchant-account-id`
(переменная окружения `PAYMENT_MERCHANT_ACCOUNT_ID`).
Кошелёк нужно создать заранее, иначе списания получат `ACCOUNT_NOT_FOUND`.
- Возврат: guard-UPDATE `CHARGED - REFUNDED` и обратный перевод в одной транзакции. 
Повторный возврат безвреден.
Возврат без списания отвечает `PAYMENT_REFUNDED`: цель денег у продавца нет достигнута.
- Бизнес-отказ (`INSUFFICIENT_FUNDS`, `ACCOUNT_NOT_FOUND`, `CURRENCY_MISMATCH` и др.) 
откатывает первую транзакцию.
Факт отказа и ответ `PAYMENT_FAILED` записываются во второй. Повтор команды получает тот же отказ.
- Упрощение: `customerId` в команде это id счёта плательщика. 
После Keycloak счёт будет искаться по владельцу.

---

# 2. inventory-service

## Что умеет
- Остатки товара и резервы под заказ: товар временно удерживается, пока заказ оплачивается.
- Резерв в одной заявке на несколько товаров: либо резервируется всё, либо ничего.
- Подтверждение (товар списывается со склада) и освобождение резерва.
- Автоматическое снятие резерва по таймауту (по умолчанию 15 минут).
- Идемпотентность по `orderId`: повторный запрос на тот же заказ не резервирует товар второй раз.
- Ошибки в формате ProblemDetail (поле `code`).
- Своя БД: отдельный контейнер Postgres 17 (порт 5434), HTTP-порт сервиса 8081.
- Участник саги: принимает команды `RESERVE_STOCK`, `CONFIRM_STOCK`, `RELEASE_STOCK` из Kafka,
отвечает событиями и сообщает о снятии резерва по таймауту (`STOCK_EXPIRED`).

## API
| Метод и путь | Назначение |
|---|---|
| `PUT /api/v1/products/{id}/stock` | задать остаток `{"total": N}` (демонстрационный, позже только для администратора) |
| `GET /api/v1/products/{id}/stock` | `total`, `reserved`, `available` |
| `POST /api/v1/reservations` | создать резерв: `201` для нового, `200` для повтора того же заказа |
| `GET /api/v1/reservations/{id}` | состояние резерва |
| `POST /api/v1/reservations/{id}/confirm` | подтвердить (списать товар) |
| `POST /api/v1/reservations/{id}/release` | освободить резерв |

REST остаётся ручным интерфейсом и отладкой.

Пример резерва:
```bash
curl -X POST http://localhost:8081/api/v1/reservations \
 -H "Content-Type: application/json" \
 -d '{"orderId":"11111111-1111-1111-1111-111111111111","items":[{"productId":"00000000-0000-0000-0000-0000000000a1","quantity":3}]}'
```
Ошибка (не хватает товара):
```json
{
 "type": "urn:problem:insufficient-stock",
 "title": "Недостаточно товара",
 "status": 422,
 "detail": "Товар ...: доступно 2, требуется 3",
 "instance": "/api/v1/reservations",
 "code": "INSUFFICIENT_STOCK"
}
```

## Ключевые решения

### 1. Защита от овербукинга: условный UPDATE
Остаток хранится как `total` и `reserved`, доступное количество считается как `total - reserved`.
Резервирование выполняется одним запросом:
```sql
UPDATE stock SET reserved = reserved + :qty
WHERE product_id = :id AND total - reserved >= :qty
```
Если обновлено 0 строк, товара нет или его не хватает. Проверка и запись не разнесены, поэтому гонки
check-then-act нет, а конкурентов сериализует сама БД.

JPA используется только для чтения. Все записи идут через нативные `@Modifying`-запросы.

### 2. Жизненный цикл резерва
`RESERVED - CONFIRMED | RELEASED | EXPIRED`. Каждый переход выполняется как
`UPDATE ... WHERE status = 'RESERVED'`. Если обновлено 0 строк, переход уже совершил другой.
Поэтому confirm, release и таймаут не могут существовать одновременно.

Срок жизни проверяется в самом `UPDATE`, а не в Java: confirm требует `expires_at > now`,
снятие по таймауту требует `expires_at <= now`.

| Состояние резерва | confirm | release |
|---|---|---|
| `RESERVED`, не истёк | `CONFIRMED` | `RELEASED` |
| `RESERVED`, истёк, таймер ещё не снял | `409 RESERVATION_EXPIRED` | `RELEASED` |
| `CONFIRMED` | `200` (повтор) | `409 INVALID_RESERVATION_STATE` |
| `RELEASED` | `409 INVALID_RESERVATION_STATE` | `200` (повтор) |
| `EXPIRED` | `409 RESERVATION_EXPIRED` | `200` (цель достигнута) |

### 3. Идемпотентность по заказу
`reservations.order_id` уникален, резерв создаётся через `INSERT ... ON CONFLICT DO NOTHING`.
- Тот же заказ и тот же состав: возвращается существующий резерв.
- Тот же заказ и другой состав: `409 ORDER_ALREADY_RESERVED`.
- Для саги повтор `RESERVE_STOCK` по заказу с резервом в `RELEASED` или `EXPIRED` 
отвечает отказом `RESERVATION_NOT_ACTIVE`.

### 4. Несколько товаров и дедлоки
Позиции заявки объединяются и обрабатываются в одном порядке по `productId`.
Тот же порядок используется в reserve, confirm, release и снятии по таймауту. Заявки с товарами
A,B и B,A не могут заблокировать друг друга. Любая ошибка откатывает резерв целиком.

### 5. Снятие резервов по таймауту
`@Scheduled` берёт список просроченных резервов пачкой. Каждый резерв снимается в своей короткой транзакции:
сначала `SELECT ... FOR UPDATE SKIP LOCKED`, затем `UPDATE` статуса, затем возврат остатка.
- Сбой одного резерва не откатывает остальные.
- При нескольких экземплярах сервиса двойного снятия нет: занятую строку другой экземпляр пропускает.
- В той же транзакции, что и снятие, в outbox пишется событие `STOCK_EXPIRED`.
Order-service по нему отменяет заказ. Раньше таймер освобождал товар молча.

### 6. Ответы на команды саги
- Успешный ответ пишется в outbox в той же транзакции, что и изменение остатков.
- Отказ (`INSUFFICIENT_STOCK`, `PRODUCT_NOT_FOUND` и др.) откатывает бизнес-транзакцию, 
поэтому ответ `STOCK_REJECTED` или `STOCK_CONFIRM_FAILED` записывается второй, отдельной транзакцией.
- `RELEASE_STOCK` идемпотентен и ответа-отказа не имеет. При аномалии (например, резерв уже `CONFIRMED`)
команда после трёх повторов уходит в `inventory.commands.DLT`.

## Тесты
Все тесты работают на настоящем Postgres 17 (Testcontainers), один контейнер на весь прогон.
- Схема: ограничения БД действительно срабатывают.
- Сервис и REST: откат при нехватке товара, идемпотентность, формат ошибок, повторные вызовы.
- Снятие по таймауту: изоляция сбоев, два параллельных планировщика, пачки больше размера батча.
- Конкуренция: 100 потоков на 10 единиц дают ровно 10 успехов, 
100 одинаковых заказов дают один резерв, встречный порядок товаров проходит без дедлока.
- Гонки переходов: confirm и release на одном резерве, confirm и таймер на границе TTL: 
победитель один, остаток освобождается один раз.
- После каждого конкурентного теста независимая сверка проверяет, что `stock.reserved` равен сумме 
позиций активных резервов.
- Сага: обработчик команд (успех, отказ, повтор, `reserve` после `release`, `confirm` просроченного резерва)
и сквозной путь Kafka - обработчик - outbox - Kafka.
- Защиты проверены мутациями: убирал условие, и нужный тест падал.

---

# 3. order-service и сага

## Что умеет
- Принимает заказ и ведёт его через сагу: резерв товара, оплата, подтверждение резерва.
- Компенсации: освобождение резерва, возврат платежа, отмена заказа.
- Состояние заказа хранится в одной колонке `orders.status`.
- Общение с inventory и payment через Kafka. Сообщения фиксируются через Outbox.
- Своя БД: Postgres 17 (порт 5435), HTTP-порт сервиса 8082.

## API
| Метод и путь | Назначение |
|---|---|
| `POST /orders` | создать заказ: `202 Accepted`, заголовок `Location`, тело с заказом в статусе `NEW` |
| `GET /orders/{id}` | заказ, позиции и текущий статус |

Результат саги неизвестен в момент ответа, поэтому `202`. Клиент следит за статусом через `GET`.

```bash
curl -X POST http://localhost:8082/orders \
  -H "Content-Type: application/json" \
  -d '{"customerId":"<id счёта плательщика>","currency":"RUB",
       "items":[{"productId":"00000000-0000-0000-0000-0000000000a1","quantity":2,"unitPrice":10.50}]}'
```

Дубли товара в запросе склеиваются, сумма считается на сервере. Один товар с разными ценами даёт `400`.

## Сага

```
NEW --ReserveStock--> inventory
  STOCK_RESERVED         : NEW -> STOCK_RESERVED, команда CHARGE_PAYMENT
  STOCK_REJECTED         : NEW -> REJECTED
STOCK_RESERVED
  PAYMENT_CHARGED        : -> PAID, команда CONFIRM_STOCK
  PAYMENT_FAILED         : -> CANCELLING, команда RELEASE_STOCK
  STOCK_EXPIRED          : -> CANCELLED (резерв уже снят таймером)
PAID
  STOCK_CONFIRMED        : -> CONFIRMED
  STOCK_CONFIRM_FAILED   : -> CANCELLING, команда REFUND_PAYMENT
CANCELLING
  STOCK_RELEASED / PAYMENT_REFUNDED : -> CANCELLED
```

Особые случаи:
- Деньги списаны, а `confirm` вернул `RESERVATION_EXPIRED`: заказ идёт в `CANCELLING`, платёж возвращается.
- Поздний `PAYMENT_CHARGED` у отменённого заказа: состояние не меняется, уходит `REFUND_PAYMENT`.
- Дубли и ответы не по порядку: игнорируются.

## Ключевые решения

### 1. Оркестрация вместо хореографии
Логика саги живёт в одном сервисе, компенсации явные.

### 2. Редьюсер саги
`SagaReducer` это чистая функция: заказ и тип сообщения на входе, новое состояние и команды на выходе.
Не знает ни про БД, ни про Kafka и проверяется юнит-тестами. Независимая проверка:
каждое решение должно быть допустимо по таблице `OrderStatus.canTransitionTo`.

### 3. Идемпотентность по состоянию
Обработка ответа это одна транзакция: чтение заказа, решение редьюсера, guard-UPDATE `WHERE status = :from`,
команды в outbox. Дубль даёт `IGNORE`, а при гонке двух одинаковых ответов один UPDATE получает 0 строк 
и команду не пишет.
Таблицы обработанных сообщений нет. Состояние записывается условным UPDATE, `@Version` в order нет.

### 4. Outbox
Во всех трёх сервисах есть таблица `outbox` (order: V1, inventory: V2, payment: V5).
- Запись в outbox идёт в той же транзакции, что и смена состояния (`OutboxWriter`, `Propagation.MANDATORY`).
- `OutboxRelay` берёт пачку `FOR UPDATE SKIP LOCKED` по порядку `created_at, id`,
отправляет синхронно и помечает отправленной. На первой ошибке пачка останавливается, чтобы не нарушить порядок.
- Доставка at-least-once. Дубли обезвреживаются идемпотентными получателями.
- Планировщик `OutboxPublisher` не транзакционный и включается флагом `<сервис>.outbox.enabled`.
В тестах relay вызывается вручную.

### 5. Kafka
| Топик | Кто пишет | Кто читает |
|---|---|---|
| `inventory.commands` | order | inventory |
| `inventory.events` | inventory | order |
| `payment.commands` | order | payment |
| `payment.events` | payment | order |

3 партиции, ключ сообщения `orderId`: порядок сообщений заказа сохраняется. Конверт сообщения:
`messageId`, `type`, `orderId`, `occurredAt`, `payload`. Контракты продублированы в каждом сервисе.
Неудачные сообщения после 3 повторов по 1 секунде уходят в `<топик>.DLT`.

### 6. Деньги и цена
Деньги это `NUMERIC(19,2)` и `BigDecimal`. Цена товара приходит в запросе.

## Тесты
- Юнит: таблица переходов `OrderStatus` (все пары), `SagaReducer` (все ветки и компенсации).
- Интеграционные: схема, guard-переходы, создание заказа, `SagaService`
(успех, отказы, дубли, 10 одновременных одинаковых ответов дают ровно одну команду), 
REST, публикация outbox в Kafka.
- Сквозные (`e2e-tests`): Kafka и PostgreSQL в Testcontainers, три сервиса запускаются отдельными 
процессами из собранных jar.
Сценарии: успех, нет товара, нет денег, резерв истёк при недоступном payment,
недоступный inventory при создании заказа, 5 заказов на 3 штуки.

Сквозные тесты идут отдельным профилем и не входят в обычную сборку.

## Запуск
```bash
docker compose -f infra/docker-compose.yml up -d
./mvnw -B -DskipTests package
# в трёх терминалах:
./mvnw -pl payment-service spring-boot:run
./mvnw -pl inventory-service spring-boot:run
./mvnw -pl order-service spring-boot:run
```
Перед первым заказом:
1. создайте кошелёк продавца в payment и запустите payment с `PAYMENT_MERCHANT_ACCOUNT_ID=<id кошелька>`;
2. создайте кошелёк плательщика и пополните его (`topups`);
3. задайте остаток товара в inventory (`PUT /api/v1/products/{id}/stock`);
4. создайте заказ с `customerId` равным id кошелька плательщика.

Обычная сборка и тесты:
```bash
./mvnw -B verify
```
Сквозные тесты:
```bash
./mvnw -B -Pe2e verify
```
Логи сервисов сквозного прогона: `e2e-tests/target/e2e-logs/`.
