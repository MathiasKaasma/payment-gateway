# Payment gateway

## Running it

```bash
docker compose up --build
```

Starts the gateway on 8090 and the bank simulator on 8080. Tests run with `./gradlew test` on JDK 17 or 21 (not 25), no Docker needed.

[Swagger](http://localhost:8090/swagger-ui/index.html) · [Health](http://localhost:8090/actuator/health) · [Payment metrics](http://localhost:8090/actuator/metrics/payments)

## API

```bash
curl -i -X POST localhost:8090/api/payments -H 'Content-Type: application/json' \
  -d '{"card_number": "2222405343248877", "expiry_month": 4, "expiry_year": 2030, "currency": "GBP", "amount": 1050, "cvv": "123"}'
```

`GET /api/payments/{id}` returns the same payment the POST created.

| Case | Status |
|---|---|
| POST authorized or declined | 201 |
| POST invalid input or expired card | 400, `"status": "Rejected"` plus the failing fields |
| POST bank down, timed out or sent a broken reply | 502 |
| POST bank returned 4xx (so we sent something wrong) | 500 |
| GET found | 200 |
| GET unknown id | 404 |
| GET id not a UUID | 400 |

With the bank simulator, the card's last digit decides the outcome. Odd gets authorized, 2, 4, 6 or 8 gets declined and 0 gives 502.

## Decisions

- AI helped me plan and wrote most of the tests, boilerplate and setup like Docker and metrics. The main logic I wrote myself, and I made the decisions and reviewed every line.
- Declined is 201 because the payment exists and can be fetched, the bank just said no.
- Rejected requests never reach the bank and aren't stored.
- No retries on bank failures, retrying after a timeout could authorize the card twice.
- A bank 4xx means we sent something wrong, so that's our bug and returns 500, not 502.
- Each payment gets its id and a log line before the bank call, so a failed or timed out call can still be traced.
- Only the last four card digits are stored and the CVV isn't stored at all. No card data is logged.
- Strict input. Only GBP, USD and EUR, and the amount has to be a positive integer, so `10.5` or `"100"` get rejected. The current expiry month still counts as valid.
- Payments are kept in an in-memory map, which the spec allows.
- The same record is stored and returned. I'd split them once storage needs fields the API shouldn't show.
- The bank call lives in its own client, so the service doesn't deal with HTTP or the bank's format.
- Integration tests cover the API, unit tests cover the bank client. No service unit tests since the service is thin.
- Every error logs once, INFO when it's the client's fault and ERROR when it's the bank or us.
- Docker builds the jar itself, so a fresh clone works without Java installed.

## Before production

- Merchant auth
- Postgres instead of the map
- Idempotency keys and a pending status for bank timeouts, where we don't know if the card was charged
- Alerts on any 500, the 502 rate and bank latency, plus an external uptime check for when it's down completely
- Metrics shipped to a monitoring tool, right now they only live in the app's memory
- Dashboards for the payment and bank metrics
- Bank timeouts tuned to its real latency (kept the skeleton's 10s for now)
- A circuit breaker on the bank call, so we fail fast when the bank is down
- CI running the tests and formatter check on push
- A request id on every log line, so all logs of one payment can be found together
- Run it on Kubernetes, with the liveness and readiness endpoints as its health probes
