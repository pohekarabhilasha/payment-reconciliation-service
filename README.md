# Payment Reconciliation Service

![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.x-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-blue)
![React](https://img.shields.io/badge/React-Vite-61dafb)
![JWT](https://img.shields.io/badge/Auth-JWT-purple)
![License](https://img.shields.io/badge/License-MIT-yellow)

A full-stack payment reconciliation system that matches transactions between internal records and external bank statements, flags discrepancies, and reports the results. Secured with JWT authentication.

## Live Demo

**App:** https://payment-reconciliation-service.vercel.app

**Demo login** - username: `demo` · password: `demo123`

![Screenshot](Screenshot.jpg)


> Note: the backend is hosted on a free tier and sleeps after inactivity, so the first request may take up to ~50 seconds to wake the server. Subsequent requests are fast.

## What it does

Reconciliation is the back-office process of confirming that a company's own record of transactions matches what actually settled at the bank. This service ingests two sets of transactions (internal records and a bank statement), matches them, and surfaces anything that doesn't line up.

It handles the three real outcomes of reconciliation:
- **Matched** - same reference and amount on both sides
- **Discrepancy** - same reference but a different amount (a genuine red flag)
- **Unmatched** - a transaction that exists on only one side (missing on the other)

## Features

- CSV ingestion of internal and bank transaction files
- A matching engine that reconciles by reference and amount, using `BigDecimal` for exact money comparisons
- Discrepancy detection and categorised reporting
- JWT authentication with Spring Security (protected endpoints, hashed passwords, stateless tokens)
- React dashboard to upload files, run reconciliation, and review results
- Idempotent import: a reference already saved for a source is skipped, backed by a unique constraint
- Payment lifecycle (authorized, settled, reconciled) that rejects invalid status changes

## Tech Stack

| Layer | Technology |
|----------|--------------------------------|
| Backend | Java 17, Spring Boot, Spring Data JPA, Spring Security |
| Auth | JWT (jjwt) |
| Database | PostgreSQL |
| Frontend | React (Vite) |
| Build & Deploy | Maven, Docker, Render (backend + DB), Vercel (frontend) |
| Messaging | Apache Kafka (Spring Kafka), retry and dead-letter topics |
| Testing | JUnit 5, Mockito, Testcontainers |

## API Overview

| Method | Endpoint | Description |
|--------|----------------------------------|--------------------------------|
| `POST` | `/api/auth/register` | Register a user |
| `POST` | `/api/auth/login` | Log in, returns a JWT |
| `POST` | `/api/transactions/import` | Import a CSV (source: INTERNAL or BANK) |
| `DELETE`| `/api/transactions/clear` | Clear all transactions |
| `POST` | `/api/reconciliation/run` | Run reconciliation, returns a summary |
| `GET` | `/api/transactions/matched` | List matched transactions |
| `GET` | `/api/transactions/unmatched` | List unmatched transactions |
| `GET` | `/api/transactions/discrepancies`| List discrepancies |

All endpoints except `/api/auth/**` require a valid JWT in the `Authorization: Bearer <token>` header.

## CSV Format

```
reference,amount,transactionDate,description
TXN001,100.00,2026-06-29,Payment to supplier
TXN002,250.50,2026-06-29,Invoice payment
```

## Running Locally

### Prerequisites
- Java 17 or later, Maven, PostgreSQL, Node.js

### Local infrastructure with Docker

Install [Docker Desktop](https://www.docker.com/products/docker-desktop/), then from the project folder:

```
docker compose up -d
```

This starts:

| Service | Address on your laptop | Used by |
|---|---|---|
| PostgreSQL | `localhost:5433` (user `postgres`, password `localdev`) | Reconciliation service |
| Kafka | `localhost:9092` | Both services |
| Kafka UI | http://localhost:8085 | You, to see topics and messages |
| DynamoDB Local | `http://localhost:8000` | Ingestion service |
| Prometheus | http://localhost:9090 | Collects metrics from both services |
| Grafana | http://localhost:3000 (user `admin`, password `localdev`) | "Payment processing" dashboard |

Check they are running with `docker compose ps`, and stop them with `docker compose down`.
The backend's default database URL already points at `localhost:5433`, so run it with
`DB_PASSWORD=localdev` and `JWT_SECRET` set.

### Kafka consumer

The reconciliation service reads payment messages from the `payment-authorized` topic.

- **Consumer group:** `reconciliation-service`, with 3 consumer threads for the topic's 3 partitions.
- **Key:** the account ID, so one account's payments stay in order.
- **Idempotent:** each message's `eventId` is saved with the payment, in one database transaction, so a repeated message is skipped.
- **Retries:** a failed message is retried on retry topics after 1, 2 and 4 seconds, without blocking the messages behind it.
- **Dead-letter topic:** after 4 attempts, or straight away for bad data such as broken JSON, it goes to `payment-authorized-dlt` and is saved in the `dead_letter_events` table for review.

Kafka is off by default. To run it locally, start Docker Compose, then run the backend with `APP_KAFKA_ENABLED=true`.
Send a test message from Kafka UI (http://localhost:8085) to `payment-authorized`, with key `ACC-1` and value:

```
{"eventId":"E1","paymentReference":"PAY-001","accountId":"ACC-1","amount":50.00,"currency":"EUR","occurredAt":"2026-12-27T10:00:00Z"}
```

### Anomaly detection

Payments that arrive through Kafka are checked against three rules before they are saved:

1. The amount is at or above a large payment limit (10,000 by default).
2. The amount is more than 3x the account's average, once the account has at least 3 past payments.
3. The account has made 5 or more payments in the last minute.

A payment that breaks a rule is still saved, but marked as flagged with the reason, so someone can review it.
Flagged payments are listed at `GET /api/transactions/flagged`.

### Monitoring

Both services expose metrics at `/actuator/prometheus` with Spring Boot Actuator and Micrometer.
Prometheus collects them, and Grafana shows the "Payment processing" dashboard: payments accepted and saved,
flagged payments, dead-letter messages, consumer lag, API response time, duplicates and Kafka send failures.

### Backend
1. Create a PostgreSQL database named `reconciliation`.
2. Set your database password as an environment variable `DB_PASSWORD` (the app reads it from the environment, it is never committed).
3. From the `backend` folder: `./mvnw spring-boot:run`
4. API runs at `http://localhost:8080`.

Also set `JWT_SECRET` to a random value of at least 32 characters, for example from `openssl rand -hex 32`.

### Frontend
1. From the `frontend` folder: `npm install` then `npm run dev`
2. App runs at `http://localhost:5173`.

## Testing

Unit tests cover the matching engine (matched, discrepancy, and unmatched cases) using JUnit 5 and Mockito, mocking the repository to test the logic in isolation.

```
cd backend
./mvnw test
```

## Design Notes

- **Money is handled with `BigDecimal`** and compared with `compareTo()`, never `double`, to avoid floating-point rounding errors.
- **Passwords are hashed** with BCrypt; plain-text passwords are never stored.
- **Authentication is stateless** via JWT, each request carries its own token, which scales cleanly.
- In production, the internal side would come directly from the company's transaction database and the bank side from a daily settlement file (CSV, MT940, etc.); a natural extension is to replace the file upload with a direct bank API integration for near-real-time reconciliation.

## License

MIT — see [LICENSE](LICENSE).
