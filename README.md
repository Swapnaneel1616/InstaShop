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
| 4 | `user-service` (profile + addresses) | Next |
| 5+ | cart → order → payment → Kafka/notify → rider/delivery → admin/refunds | Planned |
| Later | Valkey, Nginx, CB/retry, LB, k8s, observability | Hardening |

Docs: [`docs/phase1.md`](docs/phase1.md) · [`docs/phase2.md`](docs/phase2.md) · [`docs/phase3.md`](docs/phase3.md)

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
  USER --> UserDB[(user_db)]
  CAT --> CatDB[(catalog_db)]
  CART --> CartDB[(cart_db)]
  CART --> Valkey[(Valkey / Redis OSS)]
  ORD --> OrdDB[(order_db)]
  PAY --> PayDB[(payment_db)]
  DEL --> DelDB[(delivery_db)]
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
| Browse catalog | Availability (cache later) |
| Cart | Availability (Valkey) |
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
```

3. Start: **auth :8081** → **catalog :8082** → **gateway :8080**  

| Check | URL |
|-------|-----|
| Login | `POST http://localhost:8080/api/v1/auth/login` |
| Me | `GET http://localhost:8080/api/v1/auth/me` + Bearer |
| Stores | `GET http://localhost:8080/api/v1/stores` |

---

## Repo layout

```text
SuperApp/
├── README.md                 ← this file
├── docs/
│   ├── phase1.md             # auth
│   ├── phase2.md             # gateway
│   └── phase3.md             # catalog
├── auth-service/
├── api-gateway/
└── catalog-service/
```

---

## Roadmap (production path)

1. **user-service** — profile + addresses  
2. **cart-service** — per-store cart + Valkey  
3. **order + payment** — one cart = one pay  
4. **Kafka + notifications**  
5. **rider-auth + delivery** (OSRM/Nominatim)  
6. **Admin APIs** — sales, users, riders, refunds, reviews  
7. **Hardening** — Nginx, LB, timeouts, circuit breakers, Prometheus/Grafana  

---

## License / notes

Learning / portfolio project. Do not commit secrets (`.env`, Neon passwords, Google client secret, JWT secret). Use IDE env vars or a secret manager.
