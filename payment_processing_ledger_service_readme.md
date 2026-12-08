# Payment Processing & Ledger Service

A backend microservice built with **Java** and **Spring Boot** for payment validation, transactional ledger tracking, idempotent request handling, and low-latency read caching with **PostgreSQL** and **Redis**.

---

## Key Features

* **Payment Validation & Ledger Flow:** Validates incoming payment payloads, persists immutable debit/credit ledger entries, and tracks transaction lifecycle states (`PENDING`, `COMPLETED`, `FAILED`) inside atomic PostgreSQL transactions.
* **Idempotency Key Enforcement:** Prevents duplicate debits or double processing when clients or upstream services retry timed-out requests using a unique `Idempotency-Key` header.
* **Redis Read Caching with TTL:** Caches frequently queried payment and account lookups in Redis with time-to-live (TTL) expiration and cache eviction on state updates, reducing PostgreSQL read queries by **40%**.
* **Stateless Authentication & Security:** Protects REST endpoints using Spring Security and JSON Web Tokens (JWT).
* **Structured Error Handling:** Centralizes validation, conflict, and domain errors into consistent JSON API responses via `@RestControllerAdvice`.

---

## Tech Stack

* **Language:** Java (17/21)
* **Framework:** Spring Boot, Spring Web, Spring Data JPA, Spring Security (JWT)
* **Relational Database:** PostgreSQL
* **Cache / Store:** Redis
* **Testing:** JUnit 5, Mockito
* **Build Tool:** Maven

---

## Architecture Overview

```text
Client / Upstream Service
        │
        ▼  (HTTP + Authorization: Bearer <JWT> + Idempotency-Key)
[Spring Boot REST API]
        │
        ├──► Idempotency & Cache Check (Redis)
        │       ├── Hit / Completed ──► Return cached payment response
        │       ├── In-Flight       ──► Reject or wait to prevent duplicate debit
        │       └── Miss            ──► Acquire short lock & proceed
        │
        ├──► Transactional Validation & Ledger Write (PostgreSQL @Transactional)
        │       ├── Validate payload, currency, and account balance/state
        │       ├── Persist payment record + debit/credit ledger entries
        │       └── Update status & evict/refresh stale Redis cache keys
        │
        └──► Return Payment Response (HTTP 200 / 201 / 409)
```

---

## Project Structure

```text
src/
├── main/
│   ├── java/com/example/ledger/
│   │   ├── config/          # Security, JWT filter, and Redis cache configuration
│   │   ├── controller/      # REST API controllers and request/response DTOs
│   │   ├── service/         # Payment validation, idempotency, and ledger business logic
│   │   ├── repository/      # Spring Data JPA repositories for payments and ledger entries
│   │   ├── entity/          # JPA entities (Payment, LedgerEntry)
│   │   └── exception/       # Custom exceptions and @RestControllerAdvice handler
│   └── resources/
│       └── application.yml  # Datasource, JPA, Redis, and JWT settings
└── test/
    └── java/com/example/ledger/
        └── service/         # Unit tests using JUnit 5 and Mockito
```

---

## API Endpoints

### 1. Initiate / Process Payment
* **Endpoint:** `POST /api/v1/payments`
* **Headers:**
  * `Authorization: Bearer <token>`
  * `Idempotency-Key: <unique-uuid-per-operation>`
  * `Content-Type: application/json`
* **Sample Request:**
  ```json
  {
    "sourceAccountId": "ACC-1001",
    "destinationAccountId": "ACC-2009",
    "amount": 1250.00,
    "currency": "INR",
    "referenceId": "ORD-98765"
  }
  ```
* **Sample Response (`201 Created`):**
  ```json
  {
    "paymentId": "PAY-55412",
    "status": "COMPLETED",
    "amount": 1250.00,
    "currency": "INR",
    "idempotentReplay": false
  }
  ```

### 2. Fetch Payment Status
* **Endpoint:** `GET /api/v1/payments/{paymentId}`
* **Headers:** `Authorization: Bearer <token>`
* **Behavior:** Checks Redis cache first (`payment:{paymentId}`); falls back to PostgreSQL on a cache miss and populates the cache with a configured TTL.

---

## Configuration & Setup

### Prerequisites
* JDK 17 or 21
* Maven 3.8+
* PostgreSQL 14+
* Redis 6+

### Environment Variables
```bash
export DB_URL=jdbc:postgresql://localhost:5432/payment_ledger_db
export DB_USERNAME=postgres
export DB_PASSWORD=your_db_password
export REDIS_HOST=localhost
export REDIS_PORT=6379
export JWT_SECRET=your_base64_secret_key
```

### Run Locally
```bash
# Run unit tests
mvn test

# Start the application
mvn spring-boot:run
```

---

## Testing

Unit tests cover service-level validation rules, idempotency behavior on duplicate keys, and ledger state transitions using **JUnit 5** and **Mockito**:

```bash
mvn test
```

---

## Future Improvements

* Implement the transactional outbox pattern for reliable event publishing to downstream notification and audit consumers.
* Add distributed locking (`SET NX PX`) for concurrent mutations on the same source account.
* Add integration tests using Testcontainers for PostgreSQL and Redis.