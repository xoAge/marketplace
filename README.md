# Marketplace: учебный маркетплейс с платежами

[![CI](https://github.com/xoAge/marketplace/actions/workflows/ci.yml/badge.svg)](https://github.com/xoAge/marketplace/actions/workflows/ci.yml)

Монорепозиторий из трёх сервисов: **payment-service**, inventory-service и order-service.

| Этап | Статус |
|---|---|
| 1. payment-service: кошельки, ledger, идемпотентность, тесты на гонки | готов |
| 2. inventory-service: резервы товара | в процессе |
| 3. order-service и Saga с компенсациями | в процессе |
| 4. Keycloak (OAuth2/OIDC) | в процессе |
| 5. OpenTelemetry | в процессе |
| 6. k6 и оптимизация SQL | в процессе |

## Стек
Java 21, Spring Boot 4.2, Spring MVC, Spring Data JPA, PostgreSQL 17, Flyway,
JUnit 5, AssertJ, MockMvc, Testcontainers, Docker Compose, Maven (monorepo, общий parent POM).

---

# 1. payment-service

## Что умеет
- Кошельки и системный счёт (внешний мир) для пополнений.
- **Двойная запись:** любая операция это перевод с двумя проводками (DEBIT и CREDIT).
  Сумма всех балансов в системе всегда равна 0.
- Пополнение, перевод, история проводок с keyset-пагинацией.
- **Идемпотентность** через заголовок `Idempotency-Key`.
- Ошибки в формате ProblemDetail (поле `code`).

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
| **`SELECT ... FOR UPDATE`** | **основной механизм** |
| `CHECK` в БД | третья линия защиты |

Счета блокируются **по возрастанию id**, независимо от направления перевода.
Так встречные переводы A в B и B в A не могут заблокировать друг друга.

### 4. Идемпотентность
- `INSERT ... ON CONFLICT DO NOTHING` по первичному ключу `(scope, key)` в **той же транзакции**, что и перевод.
- Тот же ключ и то же тело: возвращается сохранённый ответ (заголовок `Idempotent-Replayed: true`).
- Тот же ключ и другое тело: `422 IDEMPOTENCY_KEY_REUSED`. 
Тело сравнивается по SHA-256 канонической строки, а не сырого JSON.
- Параллельные дубликаты: второй ждёт на индексе до коммита первого, потом получает его результат.
- Бизнес-ошибка откатывает транзакцию вместе с ключом, поэтому повтор после пополнения пройдёт.