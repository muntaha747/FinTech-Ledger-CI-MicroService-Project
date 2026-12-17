# Ledger Microservice API

Double-entry ledger: every money movement writes balanced DEBIT/CREDIT entries, balances can't go negative,
and the same `reference` sent twice is processed only once (safe retries).

## Run locally

```bash
export DB_URL=jdbc:mysql://localhost:3306/ledgerdb
export DB_USERNAME=ledger
export DB_PASSWORD=yourpassword
mvn spring-boot:run
```

## Endpoints

| Method | Path | What it does |
|---|---|---|
| POST | `/api/v1/accounts` | Open an account |
| GET | `/api/v1/accounts/{accountNumber}` | Account details and balance |
| POST | `/api/v1/accounts/{accountNumber}/freeze` | Freeze an account |
| GET | `/api/v1/accounts/{accountNumber}/entries?page=0&size=20` | Statement (newest first) |
| POST | `/api/v1/accounts/{accountNumber}/deposits` | Deposit money |
| POST | `/api/v1/accounts/{accountNumber}/withdrawals` | Withdraw money |
| POST | `/api/v1/transfers` | Move money between two accounts |
| GET | `/actuator/health/liveness`, `/actuator/health/readiness` | Kubernetes probes |
| GET | `/actuator/prometheus` | Metrics for Prometheus |

## Try it

```bash
# Open two accounts (copy the accountNumber from each response)
curl -s -X POST localhost:8080/api/v1/accounts -H 'Content-Type: application/json' \
  -d '{"ownerName":"Alice","currency":"CAD"}'
curl -s -X POST localhost:8080/api/v1/accounts -H 'Content-Type: application/json' \
  -d '{"ownerName":"Bob","currency":"CAD"}'

# Deposit
curl -s -X POST localhost:8080/api/v1/accounts/<ALICE>/deposits -H 'Content-Type: application/json' \
  -d '{"reference":"dep-001","amount":500.00}'

# Transfer
curl -s -X POST localhost:8080/api/v1/transfers -H 'Content-Type: application/json' \
  -d '{"reference":"tr-001","fromAccount":"<ALICE>","toAccount":"<BOB>","amount":120.00,"description":"dinner"}'

# Statement
curl -s localhost:8080/api/v1/accounts/<ALICE>/entries
```

## Error responses

| Status | When |
|---|---|
| 400 | Missing or invalid fields, bad JSON |
| 404 | Account not found |
| 409 | Account frozen, duplicate data |
| 422 | Not enough money, currency mismatch, amount <= 0 or more than 2 decimals |

## Custom metrics

- `ledger_transactions_posted_total{type=...}`
- `ledger_transactions_rejected_total{reason="insufficient_funds"}`
- `ledger_transactions_replayed_total` (duplicate requests safely ignored)
- `ledger_accounts_opened_total`
