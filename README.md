# Payments lab

Two Spring Boot 4.2.0 applications, Java 25, PostgreSQL 18 and Flyway. Run everything on loopback. The merchant is a small demo form and a read-only receipt in the payment service. The PSP is a separate HTTP server. All amounts are **integer fils in AED**. No card data or money is involved.

## Start here

Use a JDK that supports release 25, Maven, Docker Compose, curl and OpenSSL. On this Mac the installed JDK 27 works.

```sh
cd ~/src/payments-lab
./run.sh
```

Open [the merchant demo](http://127.0.0.1:8081/). Create a checkout, inspect the JSON and continue to the simulated PSP. Check the status before paying. Then approve or decline, refresh the JSON and compare the two states. Reopen the same checkout URL to resend the webhook. The simulator uses a fresh signature for the same event ID.

- Run `./run.sh stop` from this directory or press Ctrl+C in the launch terminal to stop both Java processes. Changes to Java code require a rebuild with `./run.sh`.
- Run `docker compose stop db` to stop the database. Its named volume keeps the records.
- Read `target/payment.log`, `target/psp.log` and `target/build.log` if something fails.
- An IDE can run [PaymentApplication](payment-service/src/main/java/lab/payments/PaymentApplication.java) and [MockPspApplication](mock-psp/src/main/java/lab/psp/MockPspApplication.java) separately with the database up. Set the same `WEBHOOK_SECRET` for both. The launcher generates one for you. The standalone configuration has a public local-only fallback.

## Trace a request

Send one payment request, keep the key and repeat the command. Change the amount with the same key to see a conflict. Generate a new key for a different purchase.

```sh
key=$(uuidgen)
curl -i http://127.0.0.1:8081/api/v1/payments \
  -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $key" \
  -d '{"merchantReference":"ORD-12345","amount":15000,"currency":"AED"}'
```

Open the returned `redirectUrl` and use the `Location` header to find the payment's status endpoint.

| Owner | Request | Result |
|---|---|---|
| API on 8081 | `POST /api/v1/payments` | 201 with a payment ID, status and checkout URL. Same key and payload returns the current payment. A conflicting payload gets 409. |
| API | `GET /api/v1/payments/{paymentId}` | Current payment JSON or 404 |
| PSP on 9090 | `POST /sessions` | One checkout per payment ID in this simulator process |
| PSP | `GET /checkout/{paymentId}` | Approve, decline or resend a decision |
| PSP | `POST /checkout/{paymentId}` | Send the signed HTTP callback and then redirect the browser |
| API | `POST /api/v1/webhooks/psp` | 204 after commit, 401 for an invalid signature, 409 for incompatible payment details or state |
| API | `GET /return/{paymentId}` | Read-only receipt. Reloading the page has no payment side effects. |

## First code walkthrough

1. Start at [PaymentController.create](payment-service/src/main/java/lab/payments/PaymentController.java). Spring binds JSON to a [record](payment-service/src/main/java/lab/payments/CreatePayment.java). Validation rejects a blank reference, nonpositive amount or unsupported currency.
2. Read the constructor of [PaymentService](payment-service/src/main/java/lab/payments/PaymentService.java). It asks for a repository and a [PaymentGateway](payment-service/src/main/java/lab/payments/PaymentGateway.java). Spring supplies [MockPspClient](payment-service/src/main/java/lab/payments/MockPspClient.java) because it is the only component implementing that interface. The actual PSP runs in the other JVM.
3. Inspect [the migration](payment-service/src/main/resources/db/migration/V1__payments.sql) and [PaymentRepository](payment-service/src/main/java/lab/payments/PaymentRepository.java). PostgreSQL reserves a unique key in a short transaction. The HTTP call happens outside that transaction. The same payment ID lets the PSP recognize a retry. A conditional update advances CREATED to PENDING.
4. [CheckoutController](mock-psp/src/main/java/lab/psp/CheckoutController.java) records the simulated decision. [WebhookSender](mock-psp/src/main/java/lab/psp/WebhookSender.java) signs the timestamp, a dot and the exact JSON bytes with HMAC-SHA256. [WebhookController](payment-service/src/main/java/lab/payments/WebhookController.java) verifies them before parsing, with a five-minute tolerance.
5. Follow `PaymentService.receive` to [Payment.complete](payment-service/src/main/java/lab/payments/Payment.java). A row lock serializes updates. The event must match the payment ID, session, amount and currency. A repeat of the same outcome does nothing. A conflicting terminal outcome is rejected. The browser reads the committed state.

Inspect the last five payments directly in PostgreSQL.

```sh
docker compose exec db psql -U payments -d payments -c \
  'SELECT merchant_reference, amount, status, event_id FROM payments ORDER BY created_at DESC LIMIT 5'
```

## Tests and first exercise

```sh
docker compose up -d --wait db
mvn test
# With both applications running
mvn -pl payment-service -Dtest=PaymentFlowIT test
```

[PaymentTest](payment-service/src/test/java/lab/payments/PaymentTest.java) rolls back each database test. [PaymentFlowIT](payment-service/src/test/java/lab/payments/PaymentFlowIT.java) makes real HTTP requests, including five concurrent creations and two simultaneous callbacks. It leaves synthetic orders for inspection.

**Exercise** — In `PaymentTest`, add a test for an event with the right amount but the wrong session ID. Assert that it fails and that the payment stays PENDING. Then explain why the row lock is in `receive` and why the gateway call is outside a database transaction.

## Demo limits

- Single merchant, no merchant authentication, local credentials and a simulated PSP. Keep the services local and use fictional data only.
- The payment database persists. PSP sessions and decisions live in memory. After a simulator restart, create a new checkout with a new key. An old pending checkout link may return 404.
- The PSP sends the callback synchronously before redirecting and supports manual redelivery. No scheduled retries, expiry, reconciliation, refunds or real PSP integrations yet. A timeout can leave a CREATED payment. Retry the same key and body.
- To extend the lab, add a delayed webhook and show the customer a pending receipt while they wait. Then implement a reconciliation job for stale payments.
