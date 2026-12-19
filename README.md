# TechTide Stay: booking engine, channel sync and analytics

Multi-tenant hotel backend. Java 21, Spring Boot 3.4, PostgreSQL 16, Flyway, Spring Security 6.

## Run locally

```bash
cp .env.example .env          # local-only keys are pre-filled; generate your own before deploying
docker compose up --build
```

* API: http://localhost:8080
* Swagger UI: http://localhost:8080/swagger-ui.html
* OpenAPI JSON (use this to generate the TypeScript client): http://localhost:8080/v3/api-docs
* Health: http://localhost:8080/actuator/health

Without Docker for the app: `docker compose up db`, then `mvn spring-boot:run` (needs the variables from `.env`).

## First steps

1. `POST /api/auth/register` creates a user, a hotel and an OWNER membership, and returns JWTs and the hotel's `widgetPublicKey`.
2. In Swagger UI press **Authorize** and paste the access token.
3. Create a room type, add units, then `PATCH /api/admin/hotels/{hotelId}` to set `allowedOrigins` (the websites that may embed the widget).
4. Widget calls go to `/api/public/widget/{widgetKey}/...`. The hold response includes a `guestToken`; send it as `X-Booking-Token` on later guest calls.

## Tests

`mvn test` needs Docker running (Testcontainers starts PostgreSQL 16). Covered: 15-way concurrent hold (1 x 201, 14 x 409), hold expiry, iCal import/removal diff, and analytics maths (occupancy, ADR, RevPAR, commission saved).

## Design notes

* **No overbooking:** all writes to `daily_inventory` go through `InventoryService`: provision rows, `SELECT ... ORDER BY stay_date FOR UPDATE`, check, update. The `chk_no_overbooking` constraint is a second safety net.
* **Money** is BIGINT minor units. Stay ranges are `[checkIn, checkOut)`.
* **Payment secrets** are AES-256-GCM encrypted (`ENCRYPTION_MASTER_KEY`, base64 of 32 bytes) and never returned by any endpoint.
* **Webhook URLs** to register with each provider: `/api/webhooks/stripe/{hotelId}`, `/api/webhooks/paystack/{hotelId}`, `/api/webhooks/channex` (shown in `PUT payment-settings` response).
* **Guest access:** booking references are sequential, so guest lookups also require the secret `X-Booking-Token`.
* **Rate limiting** is per IP and in memory. Behind a proxy set `FORWARD_HEADERS_STRATEGY=framework`, otherwise all users share the proxy's IP.
* Every class and method has Javadoc; every endpoint has an `@Operation` summary visible in Swagger.

## Known limits

* Rate limiting is per instance (Bucket4j in-memory); use a Redis-backed bucket for a shared limit.
* iCal sync is one-room-type-capacity based: an OTA feed mapped to a room type with no unit decrements capacity, but cannot pick a specific room.
* The Channex request/response shapes follow its public docs but were not run against a live Channex account.
