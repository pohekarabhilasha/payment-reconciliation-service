# Payment Processing and Reconciliation Platform

![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.x-brightgreen)
![WebFlux](https://img.shields.io/badge/Spring-WebFlux-brightgreen)
![Kafka](https://img.shields.io/badge/Apache-Kafka-black)
![AWS](https://img.shields.io/badge/AWS-Terraform-purple)
![CI](https://github.com/pohekarabhilasha/payment-reconciliation-service/actions/workflows/ci.yml/badge.svg)
![License](https://img.shields.io/badge/License-MIT-yellow)

Two Spring Boot microservices that take in payments as they happen, pass them through Kafka, check them for anything unusual, and reconcile them against the bank's settlement file.

- **Ingestion service** (Spring WebFlux): receives payments, saves them in DynamoDB and publishes them to Kafka.
- **Reconciliation service** (Spring MVC): consumes them from Kafka, tracks each payment's lifecycle, flags anomalies, and matches payments against the bank statement.

## Architecture

```mermaid
flowchart LR
    C[Client] -->|POST /api/payments<br/>JWT + Idempotency-Key| I[Ingestion service<br/>Spring WebFlux]
    I --> D[(DynamoDB)]
    I -->|payment-authorized<br/>key = accountId| K[[Kafka]]
    K --> R[Reconciliation service<br/>Spring Boot]
    K -. retries, then .-> DLT[[Dead-letter topic]]
    R --> P[(PostgreSQL)]
    R -->|flagged payments| S[SNS] --> Q[SQS]
    U[React dashboard] -->|bank CSV, run reconciliation| R
    I & R -.-> M[Prometheus + Grafana]
```

### A payment's journey

1. A client sends `POST /api/payments` with a JWT and an `Idempotency-Key` header.
2. The **ingestion service** checks DynamoDB for the key. If it is new, it saves the payment as `AUTHORIZED` and publishes it to the `payment-authorized` topic, keyed by account ID. If the key was used before, it returns the first result.
3. The **reconciliation service** consumes the message, skips it if the event was already processed, runs the anomaly rules, and saves the payment.
4. When the bank's settlement file is uploaded, reconciliation matches it by reference and amount: `SETTLED`, then `RECONCILED`, or `EXCEPTION` when the amounts differ.

## Features

| Area | What it does |
|---|---|
| **Reactive ingestion** | Spring WebFlux and Project Reactor end to end: async DynamoDB client, non-blocking Kafka send, `Mono` chains with `flatMap`, `switchIfEmpty` and `onErrorResume` |
| **Idempotent API** | `Idempotency-Key` header with a DynamoDB conditional write. A repeated key returns the first result (200). A reused key for a different payment returns 409 |
| **Kafka** | Consumer group `reconciliation-service`, 3 partitions, account-based partitioning so each account's payments stay in order. `acks=all` with an idempotent producer |
| **Idempotent consumer** | Each `eventId` is stored in the same database transaction as the payment, so redelivered messages are skipped |
| **Retries and dead letters** | Non-blocking retry topics (1s, 2s, 4s), then `payment-authorized-dlt`. Invalid messages go straight there and are saved for review |
| **Payment lifecycle** | `AUTHORIZED -> SETTLED -> RECONCILED`, or `EXCEPTION`. Invalid moves are rejected |
| **Reconciliation** | Matches internal payments to the bank statement by reference and amount, using `BigDecimal` with `compareTo` |
| **Anomaly detection** | Rule-based: a large amount, more than 3x the account's average, or too many payments in a minute. Flagged payments are saved with the reason and alerted through SNS |
| **Security** | JWT with Spring Security on both services (servlet and reactive), BCrypt passwords, secrets from the environment, never in code |
| **Monitoring** | Actuator and Micrometer metrics, Prometheus and a provisioned Grafana dashboard: payments accepted and saved, duplicates, flagged, dead letters, consumer lag, API latency |
| **Infrastructure as code** | Terraform for AWS: ECS Fargate, ALB, ECR, RDS, DynamoDB, SNS/SQS, SSM secrets, IAM, CloudWatch |
| **CI/CD** | GitHub Actions runs every test, checks the Docker Compose stack and validates Terraform on each push. A manual workflow deploys to AWS with OIDC |

## Tech stack

| Layer | Technology |
|---|---|
| Services | Java 17, Spring Boot 4, Spring WebFlux, Project Reactor, Spring MVC, Spring Data JPA |
| Messaging | Apache Kafka (KRaft), Spring Kafka |
| Data | PostgreSQL, Amazon DynamoDB |
| Security | Spring Security, JWT (jjwt), BCrypt |
| Frontend | React (Vite) |
| Monitoring | Spring Boot Actuator, Micrometer, Prometheus, Grafana, CloudWatch |
| Cloud | AWS: ECS Fargate, ALB, ECR, RDS, DynamoDB, SNS, SQS, SSM Parameter Store, IAM, CloudWatch |
| Infrastructure | Terraform, Docker, Docker Compose |
| Testing | JUnit 5, Mockito, Testcontainers (real Kafka, PostgreSQL and DynamoDB Local), StepVerifier, WebTestClient |
| CI/CD | GitHub Actions |

## Project structure

```
backend/             Reconciliation service (port 8080)
ingestion-service/   Ingestion service, Spring WebFlux (port 8081)
frontend/            React dashboard
monitoring/          Prometheus config and Grafana dashboard
infra/terraform/     AWS infrastructure
samples/             Example internal and bank CSV files
docker-compose.yml   Kafka, PostgreSQL, DynamoDB Local, Kafka UI, Prometheus, Grafana
```

## Running locally

**You need:** Java 17+, Docker Desktop, and Node.js for the dashboard.

### 1. Start the infrastructure

```
docker compose up -d
```

| Service | Address |
|---|---|
| PostgreSQL | `localhost:5433` (user `postgres`, password `localdev`) |
| Kafka | `localhost:9092` |
| Kafka UI | http://localhost:8085 |
| DynamoDB Local | http://localhost:8000 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (user `admin`, password `localdev`) |

### 2. Start both services

Both services must use the same `JWT_SECRET` (at least 32 characters), so one login works for both.

PowerShell, in two windows:

```
cd backend
$env:JWT_SECRET="local-dev-secret-change-me-0123456789abcdef"
$env:DB_PASSWORD="localdev"
$env:APP_KAFKA_ENABLED="true"
./mvnw spring-boot:run
```

```
cd ingestion-service
$env:JWT_SECRET="local-dev-secret-change-me-0123456789abcdef"
./mvnw spring-boot:run
```

On macOS or Linux, use `export NAME=value` instead of `$env:NAME="value"`.

### 3. Send a payment through the whole flow

```
# Register and log in (reconciliation service)
curl -X POST localhost:8080/api/auth/register -H "Content-Type: application/json" -d '{"username":"demo","password":"demo123"}'
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H "Content-Type: application/json" -d '{"username":"demo","password":"demo123"}' | sed 's/.*"token":"\([^"]*\)".*/\1/')

# Send a payment (ingestion service)
curl -X POST localhost:8081/api/payments \
  -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: order-1001" -H "Content-Type: application/json" \
  -d '{"paymentReference":"TXN001","accountId":"ACC-1","amount":100.00,"currency":"EUR"}'
```

Then:

- **Kafka UI:** the message is on `payment-authorized`, with key `ACC-1`.
- `GET localhost:8080/api/transactions/unmatched` shows `TXN001` as `AUTHORIZED`.
- Send the same request again: you get 200 with the same `paymentId`, and no second payment.
- Send an amount of `25000.00` with a new key: it shows up at `/api/transactions/flagged`.
- **Grafana:** the "Payment processing" dashboard shows the counts.

### 4. Reconcile against the bank file

```
curl -X POST "localhost:8080/api/transactions/import?source=BANK" -H "Authorization: Bearer $TOKEN" -F "file=@samples/bank-statement.csv"
curl -X POST localhost:8080/api/reconciliation/run -H "Authorization: Bearer $TOKEN"
```

The dashboard (`cd frontend && npm install && npm run dev`, then http://localhost:5173) does the CSV upload and reconciliation with a button, using the files in `samples/`. It clears existing transactions before each upload.

## API

### Ingestion service (port 8081)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/payments` | Accept a payment. Headers: `Authorization`, `Idempotency-Key`. Returns 202 (new), 200 (repeat), 400, 401, 409 or 503 |

### Reconciliation service (port 8080)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/auth/register` | Register a user |
| `POST` | `/api/auth/login` | Log in, returns a JWT. A wrong username or password returns 401 |
| `POST` | `/api/transactions/import?source=INTERNAL\|BANK` | Import a CSV. Duplicate references are skipped |
| `POST` | `/api/reconciliation/run` | Run reconciliation, returns a summary |
| `GET` | `/api/transactions/matched` | Matched transactions. All list endpoints take `?page=0&size=500` (max 1000) and return the total in an `X-Total-Count` header |
| `GET` | `/api/transactions/unmatched` | Unmatched transactions |
| `GET` | `/api/transactions/discrepancies` | Amount mismatches |
| `GET` | `/api/transactions/flagged` | Payments flagged by anomaly detection |
| `DELETE` | `/api/transactions/clear` | Clear all transactions |

All endpoints except `/api/auth/**` and `/actuator/health`, `/actuator/prometheus` need `Authorization: Bearer <token>`.

### Kafka message (`payment-authorized`, key = account ID)

```json
{"eventId":"5b0c...","paymentReference":"TXN001","accountId":"ACC-1","amount":100.00,"currency":"EUR","occurredAt":"2026-12-27T10:00:00Z"}
```

## Testing

```
cd backend && ./mvnw verify
cd ingestion-service && ./mvnw verify
```

Docker must be running, because the integration tests start real Kafka, PostgreSQL and DynamoDB Local containers with Testcontainers. They cover:

- A payment flowing from the API to Kafka with the account ID as key
- A repeated `Idempotency-Key` and a repeated Kafka event each creating only one payment
- An invalid message ending up in the dead-letter table
- A very large payment being flagged
- The payment lifecycle, matching, duplicate CSV rows, each anomaly rule, SNS alerts, and the 400, 401 and 409 responses

GitHub Actions runs all of them on every push.

## Deploying to AWS

See [`infra/terraform/README.md`](infra/terraform/README.md). In short: `terraform apply`, save the deploy role as a GitHub secret, run the **Deploy to AWS** workflow, then `terraform destroy` when finished. It costs money only while it runs.

### Deployment record

Deployed to AWS (`eu-west-1`) on 28 December 2026 with Terraform (53 resources) and the **Deploy to AWS** workflow, tested end to end, then removed with `terraform destroy` to avoid running costs.

| Check through the load balancer | Result |
|---|---|
| `GET /actuator/health` | `UP` |
| `POST /api/payments` with a new `Idempotency-Key` | 202, saved as `AUTHORIZED` |
| Same request and key again | 200 with the same `paymentId`, no second payment |
| Payment flow ingestion -> Kafka -> reconciliation | Payment saved in RDS PostgreSQL as "Received from Kafka" |
| A 25,000 payment | Flagged: "Amount is at or above the large payment limit of 10000" |
| Alert for that payment | Published to SNS and received in the SQS queue |

It can be recreated at any time with the same steps.

## Live demo

**App:** https://payment-reconciliation-service.vercel.app (login `demo` / `demo123`)

![Screenshot](Screenshot.jpg)

The hosted demo runs the reconciliation service and dashboard on free hosting (Render and Vercel, with a Neon PostgreSQL database). It shows the CSV upload and reconciliation flow. Kafka, the ingestion service and AWS resources are not part of the free hosting, so run them locally with the steps above.

The backend sleeps after inactivity, so the first request can take up to about 50 seconds.

## Design notes

- **Money is `BigDecimal`**, compared with `compareTo()`, never `double`, so there are no rounding errors.
- **Idempotency at both ends.** The API uses the client's `Idempotency-Key`, and the consumer uses the `eventId`. Kafka gives at-least-once delivery, so the consumer must handle repeats.
- **Account ID as the Kafka key** keeps each account's payments in order, because one key always goes to one partition.
- **Retry topics trade ordering for throughput.** A failing message waits on a retry topic without blocking the rest, but later payments for that account can be processed first. A payment that keeps failing goes to review anyway.
- **If Kafka is down, the API returns 503.** The payment is already saved as not sent, so a retry with the same key publishes it again with the same `eventId`.
- **No blocking on the event loop.** The ingestion service uses async clients throughout. `KafkaTemplate.send()` can block briefly for metadata, so it runs on `boundedElastic`.
- **Alerts are sent after the transaction commits**, so a slow SNS call never holds a database connection, and nothing is alerted for a payment that was rolled back.
- **Anomaly detection is rule-based**, so every flag has a reason a person can read. Flagging marks a payment for review and does not block it.

## License

MIT, see [LICENSE](LICENSE).
