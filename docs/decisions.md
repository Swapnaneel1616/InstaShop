# Decision Log — InstaShop SuperApp

**Purpose:** Chronological record of every product and technical decision, why it was made, and whether it still holds.  
**Current rules:** [`architecture-decisions.md`](architecture-decisions.md) is the source of truth for how the system must be built today.  
**Related:** [`../README.md`](../README.md) · [`phase1.md`](phase1.md) · [`phase2.md`](phase2.md) · [`phase3.md`](phase3.md)

**Status values:** Accepted · Superseded (replaced by a later decision) · Planned (decided, not yet implemented) · In progress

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
  P3c["Dec 14–19 · Phase 3c Redis hardening<br/>D-040 → D-043"]
  P4["Next · Phase 4 user-service"]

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

---

### Phase 3c — Redis hardening (Dec 14–19, 2026)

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

#### D-042 — Catalog read-through cache
- **Date:** 2026-12-19
- **Decision:** Cache `catalog:stores:active` and `catalog:store:{id}:products` in Redis with a 30–60 second expiry; load from Postgres on a miss; clear on admin writes.
- **Status:** Planned (next)

#### D-043 — Optional instant access-token revocation
- **Date:** 2026-12-20
- **Decision:** On logout, store `auth:blacklist:access:{jti}` in Redis with an expiry equal to the token's remaining lifetime; the gateway rejects listed tokens.
- **Why:** Closes the up-to-15-minute window where a logged-out access token is still valid, without sticky sessions.
- **Status:** Planned (optional)

#### D-044 — Planned infrastructure
- **Decision:** OpenSearch (search), MinIO (images), Nominatim + OSRM (geo and routing), Prometheus + Grafana + Loki + OpenTelemetry/Jaeger (observability), Docker Compose → Kubernetes/k3s (deployment), Stripe/Razorpay test-mode adapter (payments).
- **Status:** Planned

---

## 4. Flows that follow from these decisions

### 4.1 System today (built)

```mermaid
flowchart TB
  Client["Client / Postman"]
  GW["api-gateway :8080<br/>JWT verify · IP rate limit"]
  AUTH["auth-service :8081<br/>login · Google · refresh · roles"]
  CAT["catalog-service :8082<br/>stores · products · prices"]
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
  CAT -.->|"cache (next)"| R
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
| 3c | Redis on auth / gateway / catalog | In progress |
| 4 | user-service (profile, addresses) | Next |
| 5 | cart-service + first gRPC (cart → catalog) | Planned |
| 6 | order + payment (idempotent checkout) | Planned |
| 7 | Kafka + notification-service | Planned |
| 8 | rider-auth, rider, delivery (GEO, OSRM) | Planned |
| 9 | search (OpenSearch) | Planned |
| 10 | media (MinIO) | Planned |
| 11 | admin APIs, refunds | Planned |
| 12 | Nginx, replicas, Resilience4j, observability, Kubernetes | Planned |
