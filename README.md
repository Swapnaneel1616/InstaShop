# InstaShop SuperApp

Production-oriented **multi-store marketplace** backend (Instacart-style UX, **InstaShop** brand).  
Java / Spring Boot microservices behind an API gateway — built for a resume / SDE-style portfolio with a clear path to million-user, open-source-first infrastructure.

---

## What we're building

| Actor | Sign-in | What they do |
|-------|---------|----------------|
| **Customer** | User | Browse shops → per-shop cart → pay that cart → order → delivery updates |
| **Admin** | Admin (`ROLE_ADMIN`) | Monitor customers, riders, store sales, reviews, refunds, deliveries |
| **Rider** | Rider (separate auth later) | Accept jobs, GPS / ETA, complete delivery |

**Commerce rule:** one shop → one cart → one payment → one order.  
Shopping another shop = another cart / payment / order.

---

## Current status

| Phase | Component | Status |
|-------|-----------|--------|
| 1 | `auth-service` `:8081` | Done |
| 2 | `api-gateway` `:8080` | Done |
| 3 | `catalog-service` `:8082` | Done |
| 3b | JWT roles `CUSTOMER` / `ADMIN` | Done |
| 3c | Valkey on auth / gateway / catalog (RL, cache, auth hot path) | Next infra |
| 4 | `user-service` (profile + addresses) | Next service |
| 5+ | cart (gRPC→catalog) → order → payment → Kafka/notify → rider/delivery → admin | Planned |
| Later | Nginx LB, OpenSearch, MinIO, CB everywhere, k8s, observability | Hardening |

**Docs:** [`docs/architecture-decisions.md`](docs/architecture-decisions.md) (locked) · [`docs/decisions.md`](docs/decisions.md) (decision log) · [`docs/phase1.md`](docs/phase1.md) · [`docs/phase2.md`](docs/phase2.md) · [`docs/phase3.md`](docs/phase3.md) · [`docs/phase4.md`](docs/phase4.md)

---

## High-level architecture (now)

```mermaid
flowchart TB
  Client[Client / Postman / future apps]
  GW[api-gateway :8080]
  AUTH[auth-service :8081]
  CAT[catalog-service :8082]
  ADB[(Neon auth_db)]
  CDB[(Neon catalog_db)]
  Google[Google ID token]

  Client --> GW
  GW -->|/api/v1/auth/**| AUTH
  GW -->|/api/v1/stores/** public| CAT
  AUTH --> ADB
  AUTH --> Google
  CAT --> CDB
```

**Important:** auth and catalog do **not** call each other. Identity rides on the **JWT**; browse is public via the gateway.

### Protocol & data law (locked)

> **External = REST + JWT. Internal sync = gRPC. Async = Kafka. GraphQL = optional BFF only.**  
> **Postgres = source of truth per service. Valkey = cache / rate limit / cart / geo / auth hot path.**  
> Full detail: [`docs/architecture-decisions.md`](docs/architecture-decisions.md).

| Protocol | Where |
|----------|--------|
| **REST** | Apps → gateway → services (ingress) |
| **gRPC** | Sync service↔service (starts with cart→catalog) |
| **Kafka** | Order/pay/notify/delivery events |
| **GraphQL** | Optional UI BFF later — **never** inside domain services |

| Store | Where |
|-------|--------|
| **PostgreSQL** | auth, catalog, user, order, payment, … |
| **Valkey** | Gateway RL; auth login RL / blacklist; catalog cache; carts; geo; idempotency |

---

## Target production architecture (full product)

```mermaid
flowchart TB
  subgraph Apps
    CU[Customer app]
    RI[Rider app]
    AD[Admin console]
  end

  CU --> NGX[Nginx / LB TLS]
  RI --> NGX
  AD --> NGX
  NGX --> GW[api-gateway N replicas]

  GW --> AUTH[auth-service CUSTOMER/ADMIN]
  GW --> RAUTH[rider-auth-service]
  GW --> USER[user-service]
  GW --> RPROF[rider-service]
  GW --> CAT[catalog-service]
  GW --> CART[cart-service]
  GW --> ORD[order-service]
  GW --> PAY[payment-service]
  GW --> REF[refund-service]
  GW --> DEL[delivery-service]
  GW --> NOTIF[notification-service]

  AUTH --> AuthDB[(auth_db)]
  AUTH --> VK[(Valkey)]
  USER --> UserDB[(user_db)]
  USER --> VK
  CAT --> CatDB[(catalog_db)]
  CAT --> VK
  CART --> CartDB[(cart_db)]
  CART --> VK
  CART -->|gRPC| CAT
  ORD -->|gRPC| CART
  ORD -->|gRPC| USER
  ORD -->|gRPC| PAY
  ORD --> OrdDB[(order_db)]
  PAY --> PayDB[(payment_db)]
  DEL --> DelDB[(delivery_db)]
  DEL --> VK
  DEL --> OSRM[OSRM / Nominatim]
  ORD --> Kafka[Apache Kafka]
  PAY --> Kafka
  Kafka --> NOTIF
  PAY --> PSP[Stripe / Razorpay adapter]
```

### Open-source–first infra (target)

| Concern | Choice |
|---------|--------|
| Edge / LB | Nginx, HAProxy / Envoy |
| Gateway | Spring Cloud Gateway |
| DB | PostgreSQL (Neon now → self-host / Patroni later) |
| Cache | Valkey / Redis OSS |
| Events | Apache Kafka |
| Objects | MinIO |
| Search | OpenSearch (later) |
| Geo / ETA | Nominatim + OSRM / GraphHopper |
| Metrics / logs | Prometheus, Grafana, Loki, Jaeger, OpenTelemetry |
| Orchestration | Docker Compose → Kubernetes / k3s |

Card payments still need a PSP adapter (Stripe/Razorpay test); business logic stays in `payment-service`.

---

## HLD — domain split

| Service | Owns | Port (local) |
|---------|------|----------------|
| **api-gateway** | Routing, JWT verify, public vs protected paths | 8080 |
| **auth-service** | Register/login/Google, JWT, refresh sessions, `CUSTOMER`/`ADMIN` | 8081 |
| **catalog-service** | Stores, products, per-store prices | 8082 |
| **user-service** | Profile, delivery addresses | 8083 (planned) |
| **cart-service** | Cart per `userId + storeId` | planned |
| **order-service** | Orders, snapshots, idempotent create | planned |
| **payment-service** | Charge / webhooks | planned |
| **rider-auth / rider-service** | Rider identity + profile | planned |
| **delivery-service** | Jobs, geo, nearest rider, ETA | planned |
| **notification-service** | Async email/push via Kafka | planned |
| **refund-service** | Refunds + admin approval | planned |

**Admin** monitors everything through `/api/v1/admin/**` + `ROLE_ADMIN` — not by putting `RIDER` on the customer user table.  
**Rider** = separate auth.

### CAP / consistency

| Flow | Priority |
|------|----------|
| Browse catalog | Availability (Valkey cache + PG) |
| Cart | Availability (Valkey + PG) |
| Auth refresh durability | Consistency (Postgres SoT; Valkey for RL/revoke) |
| Checkout / payment / refund | **Consistency** |
| Notifications / rider location | Async / availability |

---

## How it works today (detail)

### Auth (Phase 1)

- BCrypt passwords, Google ID token verify  
- Access JWT (~15m, HS256) + refresh (~7d) stored hashed in `refresh_sessions`  
- Endpoints: register, login, google, refresh, logout, logout-all, `/me`  
- JWT claims: `sub` (userId), `email`, `role`

### Gateway (Phase 2)

- Routes `/api/v1/auth/**` → `:8081`, `/api/v1/stores/**` → `:8082`  
- Public: auth login paths + stores + health  
- Protected: `/me`, `/logout-all`, … (Bearer access JWT)  
- Custom `JwtDecoder` uses same `JWT_SECRET` as auth  

### Catalog (Phase 3)

- **Store** = shop; **Product** = item; **StoreProduct** = price at that shop  
- Seed: InstaMart Local, Urban Style  
- Public GETs through gateway  

### Customer journey (target)

```text
Home → Sign in as User
  → GET /stores → enter shop → products
  → cart (that store only) → pay (Stripe/Razorpay test)
  → order placed → Kafka → notification
  → delivery job → nearest riders
```

---

## Local run

1. Neon: `auth_db`, `catalog_db` (later `user_db`)  
2. Env (IntelliJ), typical:

```text
DB_HOST=...
DB_USER=neondb_owner
DB_PASSWORD=...
JWT_SECRET=...          # auth + gateway (+ user-service later)
GOOGLE_CLIENT_ID=...    # auth only
GOOGLE_CLIENT_SECRET=...
REDIS_HOST=localhost    # Valkey — after Phase 3c
REDIS_PORT=6379
```

3. Start: **Valkey** (after 3c) → **auth :8081** → **catalog :8082** → **gateway :8080**  

| Check | URL |
|-------|-----|
| Login | `POST http://localhost:8080/api/v1/auth/login` |
| Me | `GET http://localhost:8080/api/v1/auth/me` + Bearer |
| Stores | `GET http://localhost:8080/api/v1/stores` |

---

## Repo layout

```text
SuperApp/
├── README.md
├── docs/
│   ├── architecture-decisions.md   # locked protocols / DBs / LB
│   ├── decisions.md                # chronological decision log
│   ├── phase1.md
│   ├── phase2.md
│   ├── phase3.md
│   └── phase4.md
├── auth-service/
├── api-gateway/
└── catalog-service/
```

---

## Roadmap (production path)

1. **Phase 3c** — Valkey: gateway rate limit, auth RL/blacklist, catalog cache  
2. **user-service** — profile + addresses (`user_db`)  
3. **cart-service** — per-store cart + Valkey + **gRPC → catalog**  
4. **order + payment** — gRPC to cart/user/pay; one cart = one pay  
5. **Kafka + notifications**  
6. **rider-auth + delivery** (OSRM/Nominatim + Valkey geo)  
7. **Admin APIs** — sales, users, riders, refunds, reviews  
8. **Hardening** — Nginx LB, CB/retry, OpenSearch, MinIO, Prometheus/Grafana  

---

## License / notes

Learning / portfolio project. Do not commit secrets (`.env`, Neon passwords, Google client secret, JWT secret). Use IDE env vars or a secret manager.
