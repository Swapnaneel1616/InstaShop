# Decision Log — InstaShop SuperApp

**Purpose:** Chronological record of every product and technical decision, why it was made, and whether it still holds.  
**Current rules:** [`architecture-decisions.md`](architecture-decisions.md) is the source of truth for how the system must be built today.  
**Related:** [`../README.md`](../README.md) · [`phase1.md`](phase1.md) · [`phase2.md`](phase2.md) · [`phase3.md`](phase3.md) · [`phase4.md`](phase4.md)

**Status values:** Accepted · Superseded (replaced by a later decision) · Planned (decided, not yet implemented) · In progress

**Logging rules (from D-045 onward):** every new decision records the exact time it was taken (**Date**, UTC-5) and the decision it followed (**After**). Nothing is ever deleted: replaced decisions are marked *Superseded by D-xxx*, and changes to existing entries are added as timestamped **Update** lines and listed in [§6 Update log](#6-update-log).

---

## 1. How the decisions evolved

```mermaid
flowchart LR
  subgraph Start["Where we started"]
    S1["Shopping app idea"]
    S2["NoSQL for orders"]
    S3["Stateless JWT only"]
    S4["Local Docker Postgres"]
    S5["Sync/async 'when needed'"]
    S6["gRPC only if metrics say so"]
    S7["Redis later, for carts"]
    S8["MVP first"]
  end

  subgraph Now["What we follow now"]
    N1["Multi-store marketplace<br/>customer / admin / rider"]
    N2["Postgres per service<br/>+ JSONB + OpenSearch"]
    N3["Hybrid auth<br/>15m JWT + refresh in Postgres"]
    N4["Neon Postgres in dev<br/>self-hosted later"]
    N5["REST edge · gRPC internal<br/>Kafka async · GraphQL BFF only"]
    N6["gRPC by default<br/>for internal sync calls"]
    N7["Redis core infra<br/>RL · cache · carts · geo · idempotency"]
    N8["Full production design<br/>built phase by phase"]
  end

  S1 --> N1
  S2 --> N2
  S3 --> N3
  S4 --> N4
  S5 --> N5
  S6 --> N6
  S7 --> N7
  S8 --> N8
```

**Unchanged since day one:** consistency for checkout/payment and availability elsewhere · no AWS, open-source first · dedicated auth service with Google sign-in and BCrypt · Spring Boot microservices behind a gateway · docs for every phase.

---

## 2. Decision timeline

```mermaid
flowchart TD
  P0["Oct 22–23 · Idea and principles<br/>D-001 → D-012"]
  P1["Nov 15 · Phase 1 auth-service<br/>D-013 → D-018"]
  P2["Nov 24 – Dec 4 · Phase 2 gateway + hybrid auth<br/>D-019 → D-022"]
  P3["Dec 8 · Phase 3 catalog-service<br/>D-023 → D-025"]
  P3b["Dec 10–11 · Product redefined + architecture locked<br/>D-026 → D-039"]
  P3c["Dec 14–23 · Phase 3c Redis hardening + catalog queries<br/>D-040 → D-068"]
  P4["Dec 23–30 · Phase 4 user-service (code done, tests pending)<br/>D-069 → D-079"]

  P0 --> P1 --> P2 --> P3 --> P3b --> P3c --> P4
```

---

## 3. Decisions

### Idea and principles (Oct 22–23, 2026)

#### D-001 — Build an Instacart-style multi-store shopping app
- **Date:** 2026-10-22
- **Decision:** Users register, log in, see nearby stores by location (fashion, beauty, grocery), browse each store's own inventory, and order from it.
- **Why:** Portfolio project for FAANG/SDE roles that exercises auth, catalog, carts, payments, events, geo, and scale.
- **Status:** Accepted

#### D-002 — Separate cart for each store
- **Date:** 2026-10-22
- **Decision:** The app lists many stores. A customer can add items from several stores at the same time; each store gets its own independent cart.
- **Why:** Matches how marketplaces settle with each merchant; keeps payment and order logic simple and consistent.
- **Status:** Accepted, made precise by D-028

#### D-003 — NoSQL for order history, filtering, and pagination
- **Date:** 2026-10-22
- **Decision:** Considered a NoSQL database for order details.
- **Status:** **Superseded by D-031**

#### D-004 — No AWS; open-source tools in Docker
- **Date:** 2026-10-23
- **Decision:** Avoid managed cloud services. Run open-source infrastructure (Kafka, Redis, and so on) in Docker.
- **Why:** Free, portable, and shows understanding of the infrastructure itself rather than a vendor console.
- **Status:** Accepted. Managed Postgres for development is allowed by D-023.

#### D-005 — Concurrency safety and low latency are requirements
- **Date:** 2026-10-23
- **Decision:** Design for race conditions (stock, payment, order creation) and minimal user latency from the start.
- **Status:** Accepted. Delivered through transactions, unique idempotency keys, and caching (D-031, D-035).

#### D-006 — Consistency for checkout and payment; availability everywhere else
- **Date:** 2026-10-23
- **Decision:** Checkout, payment, and refunds favour consistency. Browse, cart, notifications, and rider location favour availability.
- **Why:** Money must never be double-charged or lost; browsing should never be down.
- **Status:** Accepted

#### D-007 — Observability and API documentation from day one
- **Date:** 2026-10-23
- **Decision:** springdoc OpenAPI (Swagger) documents endpoints; Spring Boot Actuator exposes health; Prometheus and Grafana for metrics.
- **Status:** Swagger and Actuator Accepted (in use). Prometheus/Grafana Planned (hardening phase).

#### D-008 — Microservices with sync and async communication
- **Date:** 2026-10-23
- **Decision:** Split into services. Use synchronous calls only when the caller needs an immediate answer; use asynchronous messaging otherwise.
- **Status:** Accepted, made specific by D-033

#### D-009 — Nginx as reverse proxy, Kafka for async
- **Date:** 2026-10-23
- **Decision:** Nginx at the edge; Apache Kafka for events.
- **Status:** Accepted. Nginx timing set by D-019. Kafka Planned (notifications phase).

#### D-010 — Phase-by-phase build, developer writes the code
- **Date:** 2026-10-23
- **Decision:** Build one service per phase, with a `docs/phaseN.md` for each phase (HLD, LLD, flows).
- **Status:** Accepted

#### D-011 — Dedicated auth service with Google sign-in and hashed passwords
- **Date:** 2026-10-23
- **Decision:** `auth-service` owns registration, login, and Google sign-in (server-side ID token verification). Passwords hashed with BCrypt. Every service uses Spring Security.
- **Status:** Accepted

#### D-012 — Core stack
- **Date:** 2026-10-23
- **Decision:** Java 25, Spring Boot 4.x, Spring Security, Spring Data JPA, Lombok, springdoc OpenAPI, Maven.
- **Status:** Accepted

---

### Phase 1 — auth-service (Nov 15, 2026)

#### D-013 — Project name "InstaShop"
- **Date:** 2026-11-15
- **Status:** Accepted

#### D-014 — Secrets via environment variables, never committed
- **Date:** 2026-11-15
- **Decision:** `JWT_SECRET`, Google credentials, and database credentials come from environment variables (IntelliJ run configurations now, a secret manager later). Root `.gitignore` excludes secret files.
- **Status:** Accepted

#### D-015 — Store timestamps as `Instant`
- **Date:** 2026-11-15
- **Decision:** Use `Instant` (UTC) for `createdAt` / `updatedAt` instead of `LocalDateTime`.
- **Why:** An absolute point in time with no time-zone ambiguity across servers.
- **Status:** Accepted

#### D-016 — DTOs separate from entities
- **Date:** 2026-11-15
- **Decision:** API requests and responses use DTOs; entities never leave the service layer.
- **Why:** Never leak fields like password hashes; API shape can change independently of the database.
- **Status:** Accepted

#### D-017 — Uniform error responses
- **Date:** 2026-11-15
- **Decision:** `ApiException` plus `@RestControllerAdvice` returns a standard `ApiError` JSON (timestamp, status, error, message, path). Login errors never reveal whether an email exists.
- **Status:** Accepted

#### D-018 — Pure stateless JWT authentication
- **Date:** 2026-11-15
- **Decision:** Access JWT only, no server-side session.
- **Status:** **Superseded by D-021**

---

### Phase 2 — api-gateway and hybrid auth (Nov 24 – Dec 4, 2026)

#### D-019 — Defer Nginx until there are multiple gateway instances
- **Date:** 2026-11-24
- **Decision:** No Nginx while a single gateway instance handles traffic. Add it when scaling the gateway horizontally.
- **Why:** A proxy in front of one instance adds a hop with no benefit.
- **Status:** Accepted

#### D-020 — API gateway as the single entry point
- **Date:** 2026-11-24
- **Decision:** Spring Cloud Gateway Server WebMVC on `:8080` routes every `/api/v1/**` path to its service. It verifies JWTs itself using the shared HS256 secret and separates public from protected routes.
- **Status:** Accepted

#### D-021 — Hybrid authentication: short access JWT plus revocable refresh sessions
- **Date:** 2026-12-04
- **Decision:** 15-minute HS256 access token (verified without a database lookup) plus a 7-day refresh token stored as a hash in Postgres (`refresh_sessions`). Refresh tokens rotate on every use. Endpoints: `/refresh`, `/logout`, `/logout-all`.
- **Why:** Stateless verification scales without sticky sessions, while sessions can still be revoked and users don't have to log in repeatedly.
- **Rejected alternative:** Stateful in-memory server sessions with sticky load balancing.
- **Status:** Accepted

#### D-022 — No sticky sessions
- **Date:** 2026-12-04
- **Decision:** Any gateway or service instance can serve any request. No service keeps per-user state in memory (`HttpSession` is not used; every `SecurityConfig` is `STATELESS`).
- **Why:** Identity travels in the JWT; refresh sessions live in shared Postgres; counters live in shared Redis. Instances can crash, restart, scale up, or scale down without logging anyone out, and load stays evenly spread.
- **Status:** Accepted

---

### Phase 3 — catalog-service (Dec 8, 2026)

#### D-023 — Neon (managed Postgres) for development databases
- **Date:** 2026-12-08
- **Decision:** Host development databases on Neon (`auth_db`, `catalog_db`, SSL required). Containerise the full stack later.
- **Why:** Removes local database setup overhead; still plain PostgreSQL, so it moves to self-hosted or Docker with only a connection-string change.
- **Status:** Accepted (development). Self-hosted Postgres Planned for deployment.

#### D-024 — Catalog model: Store, Product, StoreProduct
- **Date:** 2026-12-08
- **Decision:** `Store` = a shop; `Product` = a catalog item; `StoreProduct` = that item's price and availability at that shop.
- **Why:** The same product can be sold by many stores at different prices and stock levels.
- **Status:** Accepted

#### D-025 — Catalog browsing is public; auth and catalog are independent
- **Date:** 2026-12-08
- **Decision:** `GET /api/v1/stores/**` needs no login. Auth and catalog never call each other; identity travels in the JWT.
- **Status:** Accepted
- **Update (2026-12-20 03:03):** The gateway rule currently makes every method public, not only GET; D-054 restricts it to GET.

---

### Product redefined and architecture locked (Dec 10–11, 2026)

#### D-026 — Three user types; riders have separate authentication
- **Date:** 2026-12-10
- **Decision:** Customer and Admin live in `auth-service` (`Role` = `CUSTOMER` | `ADMIN`, carried as a JWT claim). Riders get a separate `rider-auth-service` and `rider-service`.
- **Why:** A customer account can never gain rider privileges; each identity system has its own lifecycle.
- **Status:** Customer/Admin Accepted (in use). Rider auth Planned.

#### D-027 — Admin monitors everything through admin APIs
- **Date:** 2026-12-11
- **Decision:** Admins see customers, riders, store sales, reviews, refunds, and deliveries through `/api/v1/admin/**` endpoints that require `ROLE_ADMIN`.
- **Status:** Planned

#### D-028 — Commerce rule: per-store cart, payment, and order
- **Date:** 2026-12-11
- **Decision:** Customers can hold active carts at multiple stores at once. Each store's cart is checked out on its own: **one cart → one payment → one order**. Shopping at 3 stores = 3 carts, 3 payments, 3 orders (and 3 deliveries).
- **Why:** Each store fulfils and is paid independently; a failure in one store's checkout never affects another store's order.
- **Implications:** cart key `cart:{userId}:{storeId}`; checkout takes one `storeId`; one payment and one delivery job per order. An optional "checkout all" later still creates one payment and one order per store.
- **Status:** Accepted

#### D-029 — Full production design from the start, built incrementally
- **Date:** 2026-12-11
- **Decision:** Target ~1M users with open-source infrastructure. Evolve existing services rather than rewriting them.
- **Status:** Accepted

#### D-030 — Full service list
- **Date:** 2026-12-11
- **Decision:** api-gateway, auth, rider-auth, user, rider, catalog, search, cart, order, payment, refund, delivery, notification, plus admin APIs and an optional GraphQL BFF.
- **Status:** Accepted (auth, gateway, catalog built; others Planned)
- **Update (2026-12-30 18:03):** user-service is also built (testing pending).

#### D-031 — PostgreSQL database per service (including orders)
- **Date:** 2026-12-11
- **Decision:** Each service owns its database (`auth_db`, `catalog_db`, `user_db`, `order_db`, …). No shared tables; services reference each other by UUID. MongoDB is not a default.
- **Orders specifically:** `orders`, `order_items`, `order_status_history` tables. Fields that vary by product category (size, colour, shade) go in a `JSONB attributes` column; the delivery address is a JSONB snapshot.
- **Why:** Order creation needs ACID transactions across several rows; `UNIQUE (idempotency_key)` prevents duplicate orders; `NUMERIC` gives exact money; admin reports are relational. NoSQL would require knowing every query pattern up front.
- **Scaling path:** indexes + keyset pagination → read replicas → OpenSearch (search/filters, fed by Kafka) → optional NoSQL read model at very large scale. Postgres stays the source of truth.
- **Status:** Accepted. Replaces D-003.

#### D-032 — gRPC only when metrics justify it
- **Date:** 2026-12-11
- **Status:** **Superseded by D-033**

#### D-033 — Protocol rules
- **Date:** 2026-12-11
- **Decision:**
  - Clients → gateway → services: **REST + JSON + JWT**
  - Service ↔ service synchronous calls: **gRPC + Protobuf** by default (first: cart→catalog, order→cart, order→user, order→payment)
  - Asynchronous events: **Apache Kafka** (OrderPlaced, PaymentCompleted, DeliveryAssigned, …)
  - **GraphQL** only as an optional UI aggregation layer (BFF), never inside a domain service
  - Live tracking: **SSE** first, WebSocket if two-way communication is needed
- **Status:** Accepted. REST in use; gRPC, Kafka, SSE Planned.

#### D-034 — Shared Protobuf contracts module
- **Date:** 2026-12-11
- **Decision:** gRPC contracts live in a versioned `contracts/` module.
- **Status:** Planned (with cart-service)

#### D-035 — Redis-compatible store as core infrastructure
- **Date:** 2026-12-11
- **Decision:** Used for gateway rate limits, auth login limits and optional access-token block list, catalog cache, carts, rider GEO search, idempotency keys, and notification dedupe. Postgres stays the source of truth (including refresh sessions).
- **Status:** Accepted (in progress)

#### D-036 — Redis for implementation (Valkey-compatible)
- **Date:** 2026-12-11
- **Decision:** Run Redis in Docker with Spring Data Redis (Lettuce). Valkey remains a drop-in replacement because it speaks the same protocol.
- **Why:** Free locally, familiar, well supported by Spring.
- **Status:** Accepted

#### D-037 — Load balancing and edge
- **Date:** 2026-12-11
- **Decision:** CDN for static files and images → Nginx (TLS, load balancing, coarse rate limits) → multiple stateless gateway instances → services. Health checks via `/actuator/health`.
- **Status:** Planned (scale-out phase)

#### D-038 — Resilience on every synchronous hop
- **Date:** 2026-12-11
- **Decision:** Resilience4j timeouts, retries only for safe/idempotent calls (never blind retries on payment), circuit breakers, bulkheads isolating order and payment.
- **Status:** Planned

#### D-039 — Phase 3c: add Redis to existing services before Phase 4
- **Date:** 2026-12-11
- **Decision:** Before building user-service, add login rate limiting (auth), edge rate limiting (gateway), and read-through caching (catalog).
- **Status:** In progress
- **Update (2026-12-20 03:03):** A hardening review added D-053 → D-061. Phase 3c is complete once D-051, D-052, and D-053 → D-059 are implemented; D-060 and D-061 can follow before deployment.
- **Update (2026-12-22 01:57):** D-051 and D-053 → D-059 implemented; D-062 (gateway) and D-064 implemented. Remaining for Phase 3c: D-062/D-063 in auth, then the catalog cache (D-042, D-052).
- **Update (2026-12-22 02:03):** D-062/D-063 implemented in auth (testing deferred). Remaining for Phase 3c: the catalog cache (D-042, D-052) and the deferred Redis-outage tests for gateway and auth.
- **Update (2026-12-23 19:56):** Catalog cache implemented (D-042, D-052, D-066, D-067). Phase 3c code is complete. Still open: the deferred Redis tests for gateway, auth, and catalog. D-060 and D-061 stay deferred until before deployment. Phase 4 (user-service) is next.
- **Update (2026-12-23 20:33):** Testing passed, confirmed by the developer. Verified: store list, sort, search, and filters; a repeated request is served from Redis (a product cache hit runs only the active-store check, with no product query); Redis stopped leaves browsing and login working. Phase 3c is **Done**. D-060 and D-061 stay deferred until before deployment.

---

### Phase 3c — Redis hardening (Dec 14–23, 2026)

#### D-040 — Login brute-force protection
- **Date:** 2026-12-14
- **Decision:** Count failed logins per IP + email in Redis (`auth:login:fail:*`). After 5 failures in 15 minutes, block for 15 minutes (`auth:login:block:*`) and return HTTP 429. A successful login clears the counters.
- **Status:** Accepted (implemented)

#### D-041 — Gateway IP rate limiting with a fixed window
- **Date:** 2026-12-19
- **Decision:** A servlet filter in the gateway counts requests per IP in Redis (`rl:ip:{ip}`, 100 requests / 60 seconds), returns 429 when over the limit, and skips `/actuator/**`.
- **Why:** Simple and atomic (one `INCR`). A servlet filter is required because the gateway is WebMVC, not reactive.
- **Future:** Token bucket via a Redis Lua script at the gateway; Nginx `limit_req` (leaky bucket) at the edge.
- **Rejected for now:** Leaky bucket inside the gateway (queues requests and holds threads; penalises normal app bursts).
- **Status:** In progress
- **Update (2026-12-20 01:20):** Filter and service reviewed with no errors; now **Accepted (implemented)**.
- **Update (2026-12-20 01:38):** Redis-down behaviour defined in D-045 (fail open).
- **Update (2026-12-20 03:03):** Client identification refined by D-053 (stop trusting `X-Forwarded-For`).

#### D-042 — Catalog read-through cache
- **Date:** 2026-12-19
- **Decision:** Cache `catalog:stores:active` and `catalog:store:{id}:products` in Redis with a 30–60 second expiry; load from Postgres on a miss; clear on admin writes.
- **Status:** Planned (next)
- **Update (2026-12-20 02:42):** Now that listings are paginated, sorted, and filtered, the cache keys are refined by D-052.
- **Update (2026-12-23 19:56):** Implemented. `CatalogService` reads Redis first for the store list, a single store, and a store's products, and loads from Postgres on a miss. TTL is 60 seconds (`app.cache.ttl-seconds`). Keys are the ones defined in D-052 and D-066. Clearing keys on admin writes stays **Planned**, because catalog has no admin write endpoints yet; until then a change can take up to 60 seconds to appear. Now **implemented (testing pending)**.
- **Update (2026-12-23 20:33):** Verified. A repeated store-list, store, or product request is returned from Redis; the catalog log shows no product query on the second call. Now **implemented and verified**.

#### D-043 — Optional instant access-token revocation
- **Date:** 2026-12-20
- **Decision:** On logout, store `auth:blacklist:access:{jti}` in Redis with an expiry equal to the token's remaining lifetime; the gateway rejects listed tokens.
- **Why:** Closes the up-to-15-minute window where a logged-out access token is still valid, without sticky sessions.
- **Status:** Planned (optional)

#### D-044 — Planned infrastructure
- **Decision:** OpenSearch (search), MinIO (images), Nominatim + OSRM (geo and routing), Prometheus + Grafana + Loki + OpenTelemetry/Jaeger (observability), Docker Compose → Kubernetes/k3s (deployment), Stripe/Razorpay test-mode adapter (payments).
- **Status:** Planned

#### D-045 — Rate limiting fails open when Redis is down
- **Date:** 2026-12-20 01:38 (UTC-5)
- **After:** D-041
- **Decision:** If Redis cannot be reached, `IpRateLimitService` catches `DataAccessException`, logs it, and lets the request through instead of returning an error.
- **Why:** A rate limiter is a protection layer, not a core feature. A Redis outage should not take the whole API down; briefly losing rate limiting is the smaller risk.
- **Trade-off:** During a Redis outage there is no IP limit. Login brute-force protection (D-040) is a separate choice and may fail closed later.
- **Status:** Accepted (implemented)

#### D-046 — Remove the N+1 query from product listing
- **Date:** 2026-12-20 01:41 (UTC-5)
- **After:** D-045
- **Decision:** Listing a store's products no longer runs one product lookup per row. First step: load the store's rows, then fetch all products in one `findAllById` and match them in memory with a map.
- **Why:** 50 products used to mean 51 queries; database round trips grow with the page and dominate latency at scale.
- **Status:** Accepted (implemented). The batch lookup was later replaced by a single join query (D-049).

#### D-047 — Offset pagination with a standard page envelope
- **Date:** 2026-12-20 02:01 (UTC-5)
- **After:** D-046
- **Decision:** `GET /stores` and `GET /stores/{id}/products` take `page` (default 0) and `size` (default 20, max 100). `page < 0` returns 400. Responses use `PageResponse` (`items`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`). Every sort ends with an ID tie-breaker so pages never repeat or skip rows.
- **Why:** Unbounded lists get slower and heavier as stores grow. Adding paging now avoids a breaking API change later, and the size cap protects the database from huge requests.
- **Future:** Keyset (cursor) pagination for deep, constantly growing lists such as order history.
- **Example:** `GET /api/v1/stores?page=0&size=2` → 2 stores plus `"totalElements": 3, "hasNext": true`.
- **Status:** Accepted (implemented)

#### D-048 — Sort only from a fixed list; no random order
- **Date:** 2026-12-20 02:20 (UTC-5)
- **After:** D-047
- **Decision:** The `sort` parameter is an enum `ProductSort`: `NAME_ASC` (default), `NAME_DESC`, `PRICE_ASC`, `PRICE_DESC`, `NEWEST`. Each option appends `sp.id ASC` as a tie-breaker. Unknown values return 400 listing the allowed values.
- **Why:** A fixed list prevents clients from sorting on arbitrary or unindexed columns. A deterministic order keeps paging correct and responses cacheable.
- **Rejected:** Random order, because it reshuffles on every request (items repeat or vanish between pages) and makes caching useless.
- **Example:** `?sort=PRICE_DESC` → most expensive first; `?sort=RANDOM` → 400.
- **Status:** Accepted (implemented)

#### D-049 — Optional filters with a single join query
- **Date:** 2026-12-20 02:42 (UTC-5)
- **After:** D-048
- **Decision:** Product listing accepts optional `category`, `minPrice`, `maxPrice`, and `q` (name search), grouped in a `ProductFilter` record. One JPQL query joins `StoreProduct` with `Product`, applies only the filters that were sent, builds `StoreProductResponse` objects directly (`select new ...`), and uses an explicit count query for paging. Input is normalised (trimmed, lowercased; blank means no filter). Negative prices or `minPrice > maxPrice` return 400.
- **Why:** Category and name live on `Product`, while price and availability live on `StoreProduct`, so filtering and sorting across both needs a join inside the database. One query plus one count replaces the batch lookup from D-046.
- **Future:** Full-text and faceted search move to OpenSearch (search-service); indexes on `store_products (store_id, available, price)` and `products (category)` as data grows.
- **Example:** `?category=grocery&minPrice=10&maxPrice=100&q=rice` → grocery items priced 10–100 whose name contains "rice".
- **Status:** Accepted (implemented). Supersedes the batch-lookup approach in D-046.

#### D-050 — Catalog error handling covers every failure type
- **Date:** 2026-12-20 02:53 (UTC-5)
- **After:** D-049
- **Decision:** catalog-service's `GlobalExceptionHandler` returns the standard `ApiError` (D-017) for: `ApiException` (the status it carries, such as 404 "Store not found"); parameter type mismatches (400, naming the parameter and listing enum values); unknown routes (404); and anything unexpected (generic 500, with the full stack trace only in the server log).
- **Why:** Clients always get one predictable error shape, and internal details (SQL, class names, stack traces) never leak.
- **Example:** `storeId=abc` → 400 "Invalid value 'abc' for parameter 'storeId'".
- **Status:** Accepted (implemented)
- **Update (2026-12-20 03:03):** The catch-all also catches Spring's built-in request errors (for example a wrong HTTP method) and returns 500; D-056 fixes this.

#### D-051 — Short Redis timeouts
- **Date:** 2026-12-20 01:38 (UTC-5)
- **After:** D-045
- **Decision:** Set `spring.data.redis.timeout` and `connect-timeout` to 500ms in the gateway and auth-service.
- **Why:** Failing open (D-045) only helps if a Redis outage is detected quickly; default timeouts would make every request hang first.
- **Status:** Planned (not yet in the yaml files)
- **Update (2026-12-21 23:55):** `timeout: 500ms` and `connect-timeout: 500ms` added to both yaml files; now **Accepted (implemented)**. Paired with the circuit breaker in D-062.
- **Update (2026-12-23 19:56):** The same 500ms `timeout` and `connect-timeout` are now also in the catalog yaml.

#### D-052 — Catalog cache keys include filters, sort, and page
- **Date:** 2026-12-20 02:42 (UTC-5)
- **After:** D-049
- **Decision:** The product listing cache key contains every input that changes the result: store ID, normalised filters, sort, page, and size (for example `catalog:store:{id}:products:{category}:{min}:{max}:{q}:{sort}:{page}:{size}`), with a 30–60 second expiry.
- **Why:** A key without these parts would return the wrong page or the wrong filter results. Normalising input first (D-049) lets equivalent requests share one entry.
- **Status:** Planned (next). Refines D-042.
- **Update (2026-12-23 19:56):** Implemented in `CatalogCache.productsKey`. The key uses the normalised category and search text, prices with trailing zeros stripped (`10`, `10.0`, and `10.00` share one key), and the capped page size. `:` and `%` inside filter text are escaped so two different filter combinations cannot produce the same key. TTL is 60 seconds. Now **implemented (testing pending)**.
- **Update (2026-12-23 20:33):** Verified with `sort=PRICE_DESC` (highest price first) and with searches and filters that correctly return only matching products, or an empty page when nothing matches. Now **implemented and verified**.

#### D-053 — Rate-limit by the real connection address, not a client header
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-041
- **Decision:** The gateway rate limiter identifies the client by `request.getRemoteAddr()` only. `X-Forwarded-For` is trusted only once a known proxy (Nginx, D-037) sits in front, and only when the request actually comes from that proxy's address.
- **Why:** The client controls `X-Forwarded-For`. Sending a different fake value on every request gives a fresh 100-request allowance each time, which makes the limit useless.
- **Example:** Today `X-Forwarded-For: 1.1.1.1`, then `1.1.1.2`, … is never limited; after the change all those requests count against the caller's one real IP.
- **Status:** Planned
- **Update (2026-12-21 23:55):** `IpRateLimitFilter.clientIp` now returns `request.getRemoteAddr()` only; now **Accepted (implemented)**.

#### D-054 — Only GET is public on catalog routes
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-025
- **Decision:** The gateway's public rule becomes `GET /api/v1/stores/**`. Any other method on catalog routes requires a valid JWT, and admin write endpoints also require `ROLE_ADMIN` (D-027).
- **Why:** The current rule makes every method public. As soon as admin endpoints such as `POST /api/v1/stores` exist, anyone could call them without logging in.
- **Status:** Planned
- **Update (2026-12-21 23:55):** Gateway `SecurityConfig` uses `.requestMatchers(HttpMethod.GET, "/api/v1/stores/**").permitAll()`; now **Accepted (implemented)**.

#### D-055 — Inactive stores are hidden everywhere
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-047
- **Decision:** `GET /stores/{id}` and `GET /stores/{id}/products` look stores up with `findByIdAndActiveTrue` / `existsByIdAndActiveTrue` and return 404 for an inactive store, matching the store list, which already shows active stores only.
- **Why:** A store an admin deactivated is hidden from the list but can still be opened and browsed directly by its ID.
- **Status:** Planned
- **Update (2026-12-21 23:55):** `StoreRepository` has `findByIdAndActiveTrue` / `existsByIdAndActiveTrue`, used by `CatalogService`; now **Accepted (implemented)**.

#### D-056 — Spring's own request errors keep their real status
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-050
- **Decision:** The catch-all handler checks for Spring's `ErrorResponse` type and returns that error's status (405 wrong method, 400 unreadable body, 415 wrong content type, 404 unknown route). Only truly unexpected errors become 500.
- **Why:** Today the catch-all turns these into 500, which hides client mistakes as server failures and pollutes error metrics.
- **Example:** `POST /api/v1/stores` → 405 instead of 500.
- **Status:** Planned
- **Update (2026-12-21 23:55):** `GlobalExceptionHandler.handleOther` passes through 4xx statuses from `ErrorResponse`; the separate `NoResourceFoundException` handler was removed as redundant. Now **Accepted (implemented)**.

#### D-057 — Cap how deep offset paging can go
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-047
- **Decision:** Reject requests with 400 when `page × size` exceeds 10,000 rows. Deeper browsing is expected to use filters, search (OpenSearch), or keyset pagination.
- **Why:** `size` is capped but `page` is not. `?page=10000000` makes Postgres read and discard millions of rows before returning anything, so a single request can load the database.
- **Status:** Planned
- **Update (2026-12-21 23:55):** `CatalogService.pageRequest` rejects `page × size ≥ 10,000` (`MAX_RESULT_WINDOW`); now **Accepted (implemented)**.

#### D-058 — Bounded search and filter input
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-049
- **Decision:** `q` and `category` are limited to 100 characters; `%` and `_` in `q` are escaped so they match literally; `minPrice` / `maxPrice` must not exceed a maximum (for example 10,000,000). Violations return 400.
- **Why:** Unbounded text makes every pattern match expensive, unescaped wildcards let `q=%` match everything, and huge numbers such as `1e999999999` can overflow Postgres and surface as 500.
- **Status:** Planned
- **Update (2026-12-21 23:55):** Implemented in `CatalogService` (`normalize` length check, `escapeLike`, `checkPrice` with `MAX_PRICE`) and the repository query (`like :namePattern escape '\\'` — Hibernate 6 treats backslash as an escape inside query strings, so the query needs two backslashes, written as four in the Java text block). Now **Accepted (implemented)**.
- **Update (2026-12-23 20:01):** Correction. On Hibernate 7.4 the four-backslash form failed at startup: `Escape character literals must have exactly a single character, but found: \\`. The query now uses `escape '\\'` (two backslashes in the Java text block, one backslash in the query). Catalog starts, and the SQL log shows `like ? escape '\'`.

#### D-059 — Services are reachable only through the gateway
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-020
- **Decision:** Backend services are not exposed to clients. In development, catalog (and later every service) binds to `127.0.0.1`; in deployment, services sit on a private Docker/Kubernetes network and only the gateway (behind Nginx) is published.
- **Why:** Calling `:8082` directly skips rate limiting and every other protection the gateway provides.
- **Status:** Planned
- **Update (2026-12-21 23:55):** catalog yaml has `server.address: 127.0.0.1`; now **Accepted (implemented)** for development. Note: call catalog directly via `127.0.0.1:8082` (some tools resolve `localhost` to IPv6 `::1`).

#### D-060 — Production-safe runtime settings
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-059
- **Decision:**
  - Query timeout of 3 seconds (`jakarta.persistence.query.timeout`) so one slow query cannot hold a request thread indefinitely
  - Flyway migrations with `ddl-auto: validate` instead of `ddl-auto: update`
  - `show-sql` off outside development
  - `DataSeeder` runs only with the `dev` profile
- **Why:** Schema changes must be versioned and reviewable, logs must not fill with SQL, and seed data must never land in a real database.
- **Status:** Planned (before deployment)

#### D-061 — Indexes for catalog queries
- **Date:** 2026-12-20 03:03 (UTC-5)
- **After:** D-049
- **Decision:** Add `store_products (store_id, available, price)` for filtering and price sorting, and `products (category)` for category filters. Name search with a leading wildcard (`%rice%`) cannot use a normal index; a `pg_trgm` index or OpenSearch (search-service) handles it later.
- **Why:** Keeps listing queries fast as stores and products grow, instead of scanning whole tables.
- **Status:** Planned

#### D-062 — Redis circuit breaker; a Redis outage never returns 500
- **Date:** 2026-12-22 00:06 (UTC-5)
- **After:** D-051
- **Decision:** After a Redis call fails, a service stops calling Redis for 30 seconds (`redisRetryAt`), then lets one request try again. During the skip window it uses its fallback instantly: the gateway allows the request (D-045), auth uses in-memory limits (D-063), catalog will read from Postgres (D-052). A Redis outage is never reported to clients as 500.
- **Why:** A timeout alone is not enough under heavy traffic. With 200 Tomcat threads each waiting 500ms for Redis, one instance can serve only ~400 requests/second; at 2,000 requests/second the rest queue up and fail, so "fail open" still becomes an outage. With the breaker, only one request per 30 seconds pays the wait. A 500 would also mislead monitoring and trigger client retry storms.
- **Rejected:** Returning 500 (wrong meaning, retry storms); waiting on Redis for every request during an outage.
- **Future:** Replace the hand-written breaker with Resilience4j `CircuitBreaker` (D-038) for metrics and configuration; same behaviour.
- **Status:** Gateway **implemented** (`IpRateLimitService`, verified with `mvnw compile` at 2026-12-22 01:29). Auth **in progress** (with D-063).
- **Update (2026-12-22 02:03):** Auth `LoginRateLimitService` now has the same 30-second `redisRetryAt` breaker; auth part **implemented (testing pending)**.
- **Update (2026-12-23 19:56):** Catalog `CatalogCache` uses the same 30-second breaker. A failed cache read is treated as a miss and the request reads Postgres; a failed write is skipped. Catalog part **implemented (testing pending)**.
- **Update (2026-12-23 20:33):** Verified with Redis stopped: browsing and login kept working, and health checks stayed UP. Now **implemented and verified** in gateway, auth, and catalog.

#### D-063 — Auth login limits fall back to in-memory counters when Redis is down
- **Date:** 2026-12-22 01:53 (UTC-5)
- **After:** D-062
- **Decision:** `LoginRateLimitService` keeps per-instance failure and block counters in Caffeine caches (same 5 failures / 15 minutes / 15-minute block, max 100,000 entries) and uses them whenever Redis is unavailable. Every Redis call is wrapped, including `onSuccess`, so a correct password never fails because of Redis.
- **Why:** Today a Redis outage makes **every** login return 500, even with the correct password — a full login outage caused by a security add-on. Failing fully open would remove brute-force protection. The local fallback keeps logins working and still limits attackers.
- **Trade-off:** Limits are per instance during an outage (3 auth instances → up to 15 attempts instead of 5). When Redis returns, shared counting resumes.
- **Rejected:** Fail closed with 500 (blocks real users); fail open with no limit (brute force during outages).
- **Status:** In progress — Caffeine dependency added to `auth-service/pom.xml`; the service class is not yet replaced.
- **Update (2026-12-22 02:03):** `LoginRateLimitService` replaced: constructor injection with `@Value` durations, `localFailures` / `localBlocks` Caffeine caches, every Redis call wrapped, local blocks checked first so an outage-time block lasts its full duration. Now **implemented (testing pending)**. Tests to run with Redis stopped: correct password → 200; 5 wrong passwords → 401, 6th → 429; one warning per 30 seconds in the log.
- **Update (2026-12-23 20:33):** Verified with Redis stopped. Now **implemented and verified**.

#### D-064 — Redis is excluded from health checks of services that work without it
- **Date:** 2026-12-22 01:30 (UTC-5)
- **After:** D-062
- **Decision:** `management.health.redis.enabled: false` in api-gateway and auth-service (and in catalog once its cache exists). `/actuator/health` answers "can this instance serve requests?", not "is every dependency up?".
- **Why:** With Redis in the health check, a Redis outage marks every gateway instance DOWN; a load balancer (Nginx/Kubernetes) would then remove all of them, turning a handled outage into a full outage. Redis problems are still visible in logs, and later in Prometheus/Grafana alerts.
- **Rule:** Only disable a dependency's health check once the service truly works without it.
- **Status:** Implemented in both yaml files (2026-12-22 01:56). **Caution:** auth's flag is already set but D-063 is not finished, so with Redis down auth would report UP while logins fail — complete D-063 promptly.
- **Update (2026-12-22 02:03):** Caution resolved — D-063 is implemented, so auth now serves logins without Redis and reporting UP is accurate.
- **Update (2026-12-23 19:56):** Catalog yaml now sets `management.health.redis.enabled: false`. Catalog serves every request from Postgres when Redis is down, so reporting UP is accurate.

#### D-065 — When circuit breakers and Nginx arrive
- **Date:** 2026-12-22 00:09 (UTC-5)
- **After:** D-062
- **Decision:** Resilience4j (circuit breakers, retries, bulkheads, D-038) is added in **Phase 5** with the first service-to-service call (cart → catalog over gRPC). Nginx (D-019, D-037) is added in **Phase 12**, when multiple gateway instances run behind it. Until then, Redis is the only shared dependency on the request path and is protected by D-062.
- **Why:** Circuit breakers protect calls between services, and none exist yet. Nginx balances traffic across several gateways and terminates TLS; with one local gateway it would only add a hop.
- **Status:** Accepted (reconfirms D-019, D-037, D-038)

#### D-066 — Cache keys cover the store list and each store, not only products
- **Date:** 2026-12-23 02:47 (UTC-5)
- **After:** D-052
- **Decision:** Three key shapes: `catalog:stores:{page}:{size}` for the store list, `catalog:store:{id}` for one store, and `catalog:store:{id}:products:{category}:{min}:{max}:{q}:{sort}:{page}:{size}` for products. Keys use the page size after capping, so `size=0` (which becomes 20) and `size=20` share one entry.
- **Why:** D-042 named only two keys, but the store list is paginated and a single store is its own endpoint. Every input that changes a response must be in its key, or one request can be answered with another request's result.
- **Status:** Implemented (testing pending)
- **Update (2026-12-23 20:33):** Verified. Now **implemented and verified**.

#### D-067 — The cache stores the response, checks the store first, and never stores errors
- **Date:** 2026-12-23 02:47 (UTC-5)
- **After:** D-066
- **Decision:**
  - Redis holds the JSON of the response the client receives (`CachedPage`, `CachedStoreProduct`, `StoreResponse`), not database rows. Cache-only DTOs are used because the API DTOs use `@Builder`, which removes the empty constructor Jackson needs to read JSON back.
  - Validation (400) and the active-store check (404) run before the cache is read. A 400 or 404 is never written to Redis.
  - An entry that cannot be read back is deleted and treated as a miss.
- **Why:** A cache hit then skips the query, the mapping, and building the JSON. Checking the store first means a store that was just deactivated returns 404 for its products immediately, instead of serving cached products for up to 60 seconds. Caching an error would keep returning it after the underlying problem was fixed.
- **Known limit:** `GET /stores/{id}` returns a cached store without asking the database, so a store deactivated in the last 60 seconds can still be opened by its ID until the entry expires. Its products return 404 immediately. Admin writes will clear the key later (D-042).
- **Status:** Implemented (testing pending)
- **Update (2026-12-23 20:33):** Verified. A repeated product request runs only the active-store check and no product query. Now **implemented and verified**.

#### D-068 — Checkout will not use the catalog cache for prices
- **Date:** 2026-12-23 19:56 (UTC-5)
- **After:** D-067
- **Decision:** The catalog cache serves browsing only. Cart and checkout read the current price and availability from Postgres (catalog, over gRPC once Phase 5 exists), never from a cached page.
- **Why:** A cached price can be up to 60 seconds old. Showing a slightly old price while browsing is acceptable; charging the wrong price is not (D-006).
- **Status:** Accepted. Applies when cart and order are built (Phases 5 and 6).

---

### Phase 4 — user-service (Dec 23–30, 2026)

#### D-069 — user-service owns customer profiles and delivery addresses
- **Date:** 2026-12-23 20:34 (UTC-5)
- **After:** D-068
- **Decision:** user-service runs on port 8083, binds to `127.0.0.1` in development (D-059), and owns the Neon database `user_db`. Login, password, and role data stay in auth-service.
- **Why:** Keeps identity and customer data in separate services with their own databases (D-031).
- **Status:** Accepted (implemented, started successfully 2026-12-27 22:25)
- **Note:** Created on Spring Boot 4.2.1; the other services use 4.1.x.

#### D-070 — user-service verifies the JWT itself
- **Date:** 2026-12-27 22:26 (UTC-5)
- **After:** D-069
- **Decision:** user-service validates the HS256 access token with the shared `JWT_SECRET`, using the same decoder setup as the gateway. Only `/actuator/health` and `/actuator/info` are public.
- **Why:** A request that reaches the service without passing through the gateway still needs a valid login. The check stays stateless (D-022).
- **Status:** Accepted (implemented, 401 without a token confirmed 2026-12-27 22:32)

#### D-071 — Identity comes only from the token
- **Date:** 2026-12-27 22:26 (UTC-5)
- **After:** D-070
- **Decision:** The user ID is read from the JWT subject and the email from the `email` claim. Endpoints use `/api/v1/users/me/...`, and request bodies accept neither a user ID nor an email.
- **Why:** A customer cannot read or change another customer's data by sending someone else's ID.
- **Status:** Accepted (implemented, testing pending)

#### D-072 — Separate profile and address tables
- **Date:** 2026-12-27 22:33 (UTC-5)
- **After:** D-071
- **Decision:** `user_profiles` uses auth-service's user UUID as its primary key and stores name and phone. `addresses` stores label, lines, city, state, postal code, country, and a default flag, linked by `user_id` with an index on it.
- **Why:** One profile per user and several addresses per user fit separate tables. The index keeps each user's address lookup fast as the table grows.
- **Status:** Accepted (implemented, testing pending)

#### D-073 — Profiles are created on first use
- **Date:** 2026-12-29 00:59 (UTC-5)
- **After:** D-072
- **Decision:** `GET /api/v1/users/me` and `PUT /api/v1/users/me` create the profile if it is missing, using `insert ... on conflict (user_id) do nothing`. The starting name is the part of the email before `@`.
- **Why:** Registering in auth-service does not need a call to user-service. If two first requests arrive together, only one profile is created and both requests succeed.
- **Status:** Accepted (implemented, testing pending)
- **Update (2026-12-30 18:03):** Address writes also create the profile if it is missing, because they lock that row (D-079).

#### D-074 — Profile updates are validated and replace the editable fields
- **Date:** 2026-12-29 00:59 (UTC-5)
- **After:** D-073
- **Decision:** `PUT /api/v1/users/me` requires a name and accepts an optional phone number with a checked format. Leaving the phone out clears it.
- **Why:** Input is rejected before it reaches the database, and PUT has a predictable full-replacement meaning.
- **Status:** Accepted (implemented, testing pending)
- **Update (2026-12-30 18:03):** `UserProfileService.update` calls `saveAndFlush` before building the response, so the response carries the new `updatedAt`.

#### D-075 — Clear 400 responses for invalid request bodies
- **Date:** 2026-12-29 00:59 (UTC-5)
- **After:** D-074
- **Decision:** user-service returns the standard `ApiError` (D-017). Validation errors list each invalid field, and a missing or malformed JSON body returns 400 through its own handler.
- **Why:** Clients can see exactly what to fix, and request-body mistakes are reported as client errors.
- **Status:** Accepted (implemented, testing pending)

#### D-076 — Address rules
- **Date:** 2026-12-27 22:33 (UTC-5)
- **After:** D-072
- **Decision:** Addresses can be listed, added, updated, deleted, and set as default. Every lookup includes the caller's user ID (`findByIdAndUserId`), so another customer's address returns 404. Each user has one default address and at most 10 addresses.
- **Why:** Addresses stay private to their owner, checkout has one clear delivery address to start from, and storage per user is bounded.
- **Status:** In progress. The table and repository exist; the address endpoints are next.
- **Update (2026-12-30 18:03):** Implemented in `AddressController`, `AddressService`, `AddressRequest`, and `AddressResponse`. Default-address and limit behaviour is defined in D-078, and concurrency protection in D-079. Now **Accepted (implemented, testing pending)**.

#### D-077 — user-service is exposed through the gateway
- **Date:** 2026-12-27 22:33 (UTC-5)
- **After:** D-076
- **Decision:** The gateway forwards `/api/v1/users/**` to `http://127.0.0.1:8083`. The existing rule that every non-public path requires a login covers it.
- **Why:** Clients keep one entry point (D-020), and user-service traffic also passes the gateway rate limit.
- **Status:** Planned
- **Update (2026-12-30 18:03):** The `user-service` route is in the gateway's `application.yaml`. Phase 4 code is complete. Now **Accepted (implemented, testing pending)**.

#### D-078 — Default address lifecycle and address limit response
- **Date:** 2026-12-30 17:57 (UTC-5)
- **After:** D-076
- **Decision:**
  - A user's first address becomes the default automatically. Later addresses start as non-default.
  - The default changes only through `PUT /api/v1/users/me/addresses/{id}/default`, which clears the flag on every other address of that user. The request body for adding or updating an address has no default flag.
  - Deleting the default address makes the oldest remaining address the default.
  - Adding an 11th address returns 409 Conflict.
  - Addresses are listed oldest first. Text is trimmed, and a blank or omitted `line2` or `state` is stored as empty.
  - Adding returns 201, deleting returns 204, and an address ID that is not a UUID returns 400.
- **Why:** Whenever a user has any address, exactly one is the default, so checkout always has a delivery address to start from. A separate endpoint keeps ordinary edits from changing the default by accident. 409 says the request is valid but conflicts with the user's current state.
- **Status:** Accepted (implemented, testing pending). Refines D-076.

#### D-079 — Address writes are serialised per user with a pessimistic lock
- **Date:** 2026-12-30 17:26 (UTC-5)
- **After:** D-076
- **Decision:** Every address write (add, update, delete, set default) first locks the caller's `user_profiles` row with `PESSIMISTIC_WRITE` (`UserProfileRepository.lockByUserId`). `UserProfileService.lockUser` creates the profile if it is missing and uses `Propagation.MANDATORY`, so it runs only inside the caller's transaction. The lock is released when that transaction commits or rolls back. Listing addresses takes no lock.
- **Why:** The 10-address limit and the single-default rule span several rows. Without a lock, two simultaneous requests could both count 9 addresses and both insert, or both create a default (D-005). Each user has exactly one profile row, even before saving any address. Only requests from the same user wait for each other.
- **Rejected alternative:** Locking the address rows themselves. A new user has no rows to lock, and existing row locks do not stop a new row from being inserted.
- **Future:** A partial unique index on `addresses (user_id) where default_address` can enforce one default in the database once Flyway is in place (D-060). `makeDefault` would then need to clear and flush the old default before setting the new one.
- **Status:** Accepted (implemented, testing pending)

---

## 4. Flows that follow from these decisions

### 4.1 System today (built)

```mermaid
flowchart TB
  Client["Client / Postman"]
  GW["api-gateway :8080<br/>JWT verify · IP rate limit"]
  AUTH["auth-service :8081<br/>login · Google · refresh · roles"]
  CAT["catalog-service :8082<br/>stores · products · prices<br/>pagination · sort · filter · Redis cache"]
  ADB[("Neon auth_db")]
  CDB[("Neon catalog_db")]
  R[("Redis")]
  G["Google ID token verify"]

  Client --> GW
  GW -->|"/api/v1/auth/**"| AUTH
  GW -->|"/api/v1/stores/** (public)"| CAT
  GW -.->|"rl:ip:*"| R
  AUTH --> ADB
  AUTH -.->|"auth:login:*"| R
  AUTH --> G
  CAT --> CDB
  CAT -.->|"catalog:* (60s)"| R
  USER["user-service :8083<br/>profiles · addresses"]
  UDB[("Neon user_db")]
  GW -->|"/api/v1/users/**"| USER
  USER --> UDB
```

### 4.2 Target system

```mermaid
flowchart TB
  subgraph Apps
    CU["Customer app"]
    RI["Rider app"]
    AD["Admin console"]
  end

  CDN["CDN"]
  NGX["Nginx · TLS · LB"]
  GW["api-gateway × N"]

  CU --> NGX
  RI --> NGX
  AD --> NGX
  CU -.-> CDN
  NGX --> GW

  GW --> AUTH["auth"]
  GW --> RAUTH["rider-auth"]
  GW --> USER["user"]
  GW --> RIDER["rider"]
  GW --> CAT["catalog"]
  GW --> SEARCH["search"]
  GW --> CART["cart"]
  GW --> ORD["order"]
  GW --> PAY["payment"]
  GW --> REF["refund"]
  GW --> DEL["delivery"]

  CART -->|gRPC| CAT
  ORD -->|gRPC| CART
  ORD -->|gRPC| USER
  ORD -->|gRPC| PAY

  ORD --> K[["Kafka"]]
  PAY --> K
  DEL --> K
  CAT --> K
  K --> NOTIF["notification"]
  K --> DEL
  K --> SEARCH

  VK[("Redis / Valkey")]
  GW -.-> VK
  AUTH -.-> VK
  CAT -.-> VK
  CART -.-> VK
  DEL -.->|GEO| VK
  ORD -.->|idempotency| VK

  PAY --> PSP["Stripe / Razorpay"]
  DEL --> OSRM["OSRM / Nominatim"]
  SEARCH --> OS[("OpenSearch")]
  CAT --> MINIO[("MinIO")]
```

Each service owns its own Postgres database (not drawn, to keep the diagram readable).

### 4.3 Communication rules

```mermaid
flowchart LR
  C["Apps"] -->|"REST + JWT"| GW["Gateway"]
  GW -->|"REST"| S1["Service A"]
  S1 -->|"gRPC (sync)"| S2["Service B"]
  S1 -->|"event (async)"| K[["Kafka"]]
  K --> S3["Service C"]
  BFF["GraphQL BFF (optional)"] -.->|"aggregates REST/gRPC"| GW
```

### 4.4 Hybrid authentication (D-021, D-022)

```mermaid
sequenceDiagram
  participant C as Client
  participant LB as Load balancer
  participant GW as Any gateway instance
  participant A as Any auth instance
  participant PG as Postgres
  participant R as Redis

  C->>LB: POST /auth/login
  LB->>GW: forward
  GW->>A: forward
  A->>R: check login block
  A->>PG: verify user, create refresh session
  A-->>C: accessToken (15m) + refreshToken (7d)

  C->>LB: GET /auth/me + Bearer accessToken
  LB->>GW: possibly a different instance
  GW->>GW: verify JWT signature (no lookup)
  GW->>A: forward
  A-->>C: 200 user

  C->>LB: POST /auth/refresh
  LB->>GW: any instance
  GW->>A: forward
  A->>PG: validate + rotate refresh session
  A-->>C: new accessToken + refreshToken
```

### 4.5 Customer journey (D-028)

```mermaid
flowchart TD
  H["Home: Sign in as User / Rider / Admin"] --> L["Customer signs in"]
  L --> B["Browse nearby stores"]
  B --> S1["Store A: add items"]
  B --> S2["Store B: add items"]
  S1 --> C1["Cart A"]
  S2 --> C2["Cart B"]
  C1 --> P1["Checkout A → Payment A"]
  C2 --> P2["Checkout B → Payment B"]
  P1 --> O1["Order A"]
  P2 --> O2["Order B"]
  O1 --> E["Kafka events → notifications"]
  O2 --> E
  O1 --> D1["Delivery job A → nearest rider"]
  O2 --> D2["Delivery job B → nearest rider"]
```

---

## 5. Build order

| Phase | Deliverable | Status |
|---|---|---|
| 1 | auth-service | Done |
| 2 | api-gateway | Done |
| 3 | catalog-service | Done |
| 3b | Roles, InstaShop seed data | Done |
| 3c | Redis on auth / gateway / catalog | Done |
| 4 | user-service (profile, addresses) | Code done, tests pending |
| 5 | cart-service + first gRPC (cart → catalog) | Planned |
| 6 | order + payment (idempotent checkout) | Planned |
| 7 | Kafka + notification-service | Planned |
| 8 | rider-auth, rider, delivery (GEO, OSRM) | Planned |
| 9 | search (OpenSearch) | Planned |
| 10 | media (MinIO) | Planned |
| 11 | admin APIs, refunds | Planned |
| 12 | Nginx, replicas, Resilience4j, observability, Kubernetes | Planned |

---

## 6. Update log

Every change to this file, newest at the bottom. Times are UTC-5.

| When | Change |
|---|---|
| 2026-12-20 01:18 | File created with D-001 → D-044 and flows |
| 2026-12-20 03:01 | Added D-045 → D-052 (fail-open rate limit, N+1 fix, pagination, sort, filters + join, catalog error handling, Redis timeouts, cache keys) |
| 2026-12-20 03:01 | D-041 and D-042: added Update lines (D-041 now implemented; D-042 keys refined by D-052) |
| 2026-12-20 03:01 | Timeline (Phase 3c now D-040 → D-052, Dec 14–20); "System today" diagram shows pagination · sort · filter on catalog |
| 2026-12-20 03:01 | Added logging rules: exact time, "After" link, nothing deleted |
| 2026-12-21 23:17 | Added D-053 → D-061 from the 2026-12-20 03:03 hardening review (rate-limit IP spoofing, GET-only public catalog, hide inactive stores, correct status for Spring errors, paging depth cap, bounded search input, gateway-only access, production settings, indexes) — all Planned |
| 2026-12-21 23:17 | Update lines added to D-025, D-039, D-041, and D-050 pointing to the new decisions; timeline now D-040 → D-061 |
| 2026-12-22 01:57 | D-051 and D-053 → D-059 marked implemented (Update lines, verified in code) |
| 2026-12-22 01:57 | Added D-062 (Redis circuit breaker, never 500), D-063 (auth in-memory fallback), D-064 (Redis out of health checks), D-065 (Resilience4j in Phase 5, Nginx in Phase 12) |
| 2026-12-22 01:57 | D-039 Update line with remaining Phase 3c work; timeline now Dec 14–22, D-040 → D-065 |
| 2026-12-22 02:03 | D-062 (auth) and D-063 marked implemented, testing pending; D-064 caution resolved; D-039 remaining work updated |
| 2026-12-23 19:56 | D-042 and D-052 marked implemented (testing pending); D-051, D-062, and D-064 extended to catalog; D-039 updated |
| 2026-12-23 19:56 | Added D-066 (cache keys for the store list and each store), D-067 (cache the response, check the store first, never cache errors), D-068 (checkout reads live prices, not the cache) |
| 2026-12-23 19:56 | Timeline now Dec 14–23, D-040 → D-068; "System today" shows the catalog cache; build order 3c marked code done, tests pending |
| 2026-12-23 20:33 | Testing confirmed. D-042, D-052, D-062, D-063, D-066, and D-067 marked implemented and verified; D-039 and build order mark Phase 3c Done |
| 2026-12-23 20:33 | D-058 correction: Hibernate 7 needs `escape '\\'` (two backslashes in the Java text block), not four |
| 2026-12-29 01:30 | Added Phase 4 decisions D-069 → D-077 (user-service, JWT check, token identity, profile and address tables, profile on first use, profile updates, request-body errors, address rules, gateway route) |
| 2026-12-29 01:30 | Timeline and build order mark Phase 4 in progress; "System today" includes user-service |
| 2026-12-29 01:31 | Linked the new `phase4.md` |
| 2026-12-30 18:03 | D-076 and D-077 marked implemented (testing pending); Update lines added to D-030, D-073, and D-074 |
| 2026-12-30 18:03 | Added D-078 (default address lifecycle and limit response) and D-079 (per-user pessimistic lock for address writes) |
| 2026-12-30 18:03 | Timeline now Dec 23–30, D-069 → D-079; "System today" routes user-service through the gateway; build order 4 marked code done, tests pending |
