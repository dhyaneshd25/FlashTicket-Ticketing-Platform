# FlashTicket

High-Throughput Event Ticketing & Flash Sale Platform — a **modular monolith**
built with Java 17, Spring Boot 3, MongoDB, Redis (Redisson), Apache Kafka,
and a server-rendered **JSP** frontend.

See `flashticket-architecture.md` (shared earlier) for the full design
rationale. This README covers getting the code running on your machine.

---

## 1. Prerequisites

Install these before anything else:

| Tool | Version | Check with |
|---|---|---|
| Java (JDK) | 17 or newer | `java -version` |
| Maven | 3.9+ | `mvn -version` |
| Docker + Docker Compose | recent | `docker --version` / `docker compose version` |

You do **not** need to install MongoDB, Redis, or Kafka locally — Docker
Compose runs all three for you.

---

## 2. Project layout

```
flashticket/
├── pom.xml                          # Maven build (WAR packaging — needed for JSP)
├── docker-compose.yml                # MongoDB + Redis + Kafka + Zookeeper + Kafka UI
├── src/main/java/com/flashticket/
│   ├── FlashTicketApplication.java
│   ├── config/                      # Redis, Kafka topics, Security, MVC/JSP wiring
│   ├── common/                      # Base entity, exception handling
│   ├── inventory/                   # Redis-backed flash-sale reservation engine
│   ├── order/                       # Order lifecycle + Transactional Outbox
│   ├── payment/                     # Payment gateway stub + circuit breaker
│   ├── notification/                # Notification stub
│   ├── ratelimit/                   # Redis Lua sliding-window rate limiter
│   ├── idempotency/                 # Redis-backed idempotent consumer guard
│   └── web/                         # MVC controllers that render the JSP pages
├── src/main/resources/
│   ├── application.yml
│   ├── scripts/sliding_window_rate_limiter.lua
│   ├── db/seed.js                   # sample shows to buy tickets against
│   └── static/{css,js}
└── src/main/webapp/WEB-INF/jsp/     # JSP frontend views
```

---

## 3. First-time setup

**Step 1 — Start the infrastructure (MongoDB, Redis, Kafka):**

Start the services with Docker Compose:

```cmd
docker compose up -d
```

MongoDB runs as a single-node replica set because the transactional outbox
requires MongoDB transactions. If not using Docker, configure your MongoDB
instance as a replica set named `rs0` and set `MONGODB_URI`.
The default URI is `mongodb://localhost:27017/flashticket?replicaSet=rs0`.
Existing PostgreSQL data is not copied automatically.

### Use MongoDB Atlas

1. In Atlas, create a database user with `readWrite` access to `flashticket`.
2. In **Network Access**, allow connections from your development machine. For
   deployment, allow the app host's outbound IPs rather than opening access to
   every IP if your hosting plan provides stable egress addresses.
3. Copy the Atlas `mongodb+srv` connection string and use the database name
   `flashticket`. It should have this shape:

   ```text
   mongodb+srv://DB_USER:URL_ENCODED_PASSWORD@CLUSTER_HOST/flashticket?retryWrites=true&w=majority&authSource=admin&appName=FlashTicket
   ```

   URL-encode special characters in the database user's password. Do not add
   the local `replicaSet=rs0` option to an Atlas SRV URI.
4. Put the complete URI in the ignored `.env` file at the project root:

   ```powershell
   MONGODB_URI=mongodb+srv://DB_USER:URL_ENCODED_PASSWORD@CLUSTER_HOST/flashticket?retryWrites=true&w=majority&authSource=admin&appName=FlashTicket
   ```

   Spring Boot imports this file automatically when you run the app from the
   project root:

   ```powershell
   mvn spring-boot:run
   ```

   Replace the placeholders with the values from Atlas. On Render, add the
   complete URI as the `MONGODB_URI` environment variable in the service's
   environment settings. The Atlas cluster supports the replica-set
   transactions required by the order/outbox flow.

When using Atlas locally, seed shows with `seed-show.bat` (requires `mongosh`
installed on Windows); the script uses `MONGODB_URI` when it is set. Redis and
Kafka are separate dependencies and must also be reachable by the app.

### Configure hosted services (for example, Render)

In the web service's **Environment** settings, add the following variables
from your Redis and Kafka providers. Do not commit credentials:

| Variable | Value |
|---|---|
| `MONGODB_URI` | Atlas URI, including the `flashticket` database name |
| `REDIS_HOST` | Redis provider hostname only (no scheme) |
| `REDIS_PORT` | Redis provider port |
| `REDIS_PASSWORD` | Redis access password/token; leave empty only if provider requires no authentication |
| `REDIS_SSL` | `true` when the Redis provider requires TLS (common for hosted Redis); otherwise `false` |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap host and port, without a protocol prefix |
| `KAFKA_SECURITY_PROTOCOL` | `SASL_SSL` for hosted TLS/SASL brokers, or `PLAINTEXT` only for a trusted private network |
| `KAFKA_SASL_MECHANISM` | Provider's mechanism, commonly `PLAIN` |
| `KAFKA_SASL_JAAS_CONFIG` | For PLAIN: `org.apache.kafka.common.security.plain.PlainLoginModule required username="KEY" password="SECRET";` |
| `FLASHTICKET_REDIS_KAFKA_ENABLED` | `true` to enable Redis/Kafka; `false` to start the web app without connecting to them (default) |

Use the exact hostname, port, TLS, and authentication values supplied by each
provider. Keep `.env` for local development; Render does not read that file.
The app's HTTP port uses Render's `PORT` automatically, with `8080` as the
local default. Once all variables are saved, redeploy/restart the service.
When the flag is `false`, the app still starts and serves non-booking pages,
but booking, seat availability, payments, and the simulation API are
unavailable. The flag only controls the app's client connections; it does not
start or stop Redis/Kafka server processes.

**Step 2 — Install dependencies and build:**

```bash
mvn clean install
```

This downloads all dependencies (Spring Boot, Redisson, spring-kafka,
Resilience4j, JSTL, etc.) and compiles the project into `target/flashticket.war`.

**Step 3 — Run the application:**

```bash
mvn spring-boot:run
```

The app starts on **http://localhost:8080**. MongoDB creates collections and
indexes as the application writes its data.

**Step 4 — Seed a sample show to buy tickets against:**

Run the helper script (requires Docker Compose services to be running):
```cmd
seed-show.bat
```
Demo user accounts are created automatically when the app starts.

**Step 5 — Restart the app** so the new show gets seeded into Redis's
availability counter:

```bash
# Ctrl+C the running process, then:
mvn spring-boot:run
```

**Step 6 — Open the frontend:**

Visit **http://localhost:8080/** — you should see the seeded show listed.
Click "View & Buy" to open the seat-purchase page and click **Buy Now**. This:

1. Calls `POST /api/orders` (rate-limited, gated by a Redis atomic decrement).
2. Redirects to `/orders/{id}/status`, which polls `GET /api/orders/{id}`
   every second until the async Kafka pipeline (Order → Outbox relay →
   Inventory/Payment consumers) marks it `CONFIRMED`.

---

## 4. Useful URLs while running

| URL | What it is |
|---|---|
| http://localhost:8080/ | JSP frontend — show listing |
| http://localhost:8080/api/shows | REST: list shows (JSON) |
| http://localhost:8080/actuator/health | Health check |
| http://localhost:8080/actuator/prometheus | Metrics (Prometheus format) |
| http://localhost:8081 | Kafka UI — inspect `orders.v1` / `payments.v1` / `notifications.v1` topics |

---

## 5. Running the test suite

```bash
mvn test
```

There are currently no test source files in the project. Docker must be
available to run the local Compose services.

---

## 6. Common issues

- **Docker Desktop fails to start ("Virtual Machine Platform not enabled" / WSL error):**
  Docker on Windows requires hardware virtualization (Intel VT-x / AMD-V) to be
  enabled in your computer's BIOS/UEFI settings.
- **JSPs return 404 or don't reflect changes:** JSP compilation happens via
  the embedded Jasper compiler at request time when
  `server.servlet.jsp.init-parameters.development=true` (already set in
  `application.yml`), so edits under `src/main/webapp` should appear on
  refresh without a restart when running via `mvn spring-boot:run`.
- **`mvn spring-boot:run` complains about missing Tomcat/Jasper classes:**
  make sure you didn't change the `packaging` in `pom.xml` away from `war` —
  JSP support depends on it.
- **Orders stay `PENDING_PAYMENT` forever:** check `docker compose logs kafka`
  and `docker compose logs mongodb`, and verify `MONGODB_URI` includes the
  correct replica-set configuration for the transactional outbox.
  Also confirm the app logs show `OutboxRelayPublisher` dispatching events; if
  Kafka isn't reachable, the Outbox rows will sit as `PENDING`/`FAILED` and
  retry automatically once Kafka is back up.

---

## 7. What's stubbed vs. production-ready

This is a working scaffold, not a finished product. Treat these as the next
things to build out:

- **Auth:** JWT validation isn't wired into a real login flow yet — the
  frontend uses a demo `userId` stored in `localStorage`. Add a real
  `/api/auth/login` issuing JWTs, and read the user from
  `SecurityContextHolder` in `OrderController` instead of trusting the
  request body.
- **Payment gateway:** `PaymentService.chargeCustomer()` is a stub that
  always succeeds. Swap in a real client (Stripe, Razorpay, etc.).
- **Outbox relay:** currently a polling publisher (`@Scheduled` every
  500ms). For higher volume, consider MongoDB change streams.
- **Seat-level selection:** `InventoryService.reserveSpecificSeat()` exists
  for assigned-seating shows but isn't wired into the frontend yet — the
  current UI only does "any N seats" via the atomic counter path.
