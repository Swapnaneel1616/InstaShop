# Architecture Decisions — InstaShop SuperApp

**Status:** Accepted (locked for the project)  
**Audience:** ~1M-user production design; open-source–first  
**Related:** [`../README.md`](../README.md), [`phase1.md`](phase1.md), [`phase2.md`](phase2.md), [`phase3.md`](phase3.md), [`phase4.md`](phase4.md)

These decisions are **fixed**. Implement them **as each phase needs them** — do not reopen casually.

---

## 1. Protocol law (strict)

```text
Clients (Web / Mobile / Admin / Rider)
    → REST + JWT (+ optional GraphQL BFF later)
        → CDN / Nginx LB
            → API Gateway (REST + JWT)
                → services via REST (ingress)
                → sync service↔service via gRPC
                → async via Kafka
```

### 1.1 REST — where it **must** live

| Place | Decision |
|-------|----------|
| Apps → gateway | **REST + HTTPS + JWT** only |
| Gateway → services (north-south ingress) | **REST + JSON** |
| Public OpenAPI / Postman / Actuator | **REST** |
| PSP webhooks (Stripe/Razorpay) | **REST** |

**Do not** expose domain services as public gRPC.  
**Do not** replace the gateway with GraphQL-only.

### 1.2 gRPC — where it **must** live

| Place | Decision |
|-------|----------|
| Browser / mobile → backend | **Never** |
| Gateway → services | Prefer **REST** (gateway is HTTP/JSON) |
| **Sync** service → service (east-west) | **gRPC + Protobuf** for every **new** internal sync call |

**First gRPC pairs (when those services exist):**

| Caller → Callee | RPC purpose |
|-----------------|-------------|
| cart → catalog | Price / availability |
| order → cart | Snapshot cart |
| order → user | Get address |
| order → payment | Charge (idempotent) |

Shared contracts live in a versioned `contracts/` (protobuf) module when gRPC starts.

### 1.3 GraphQL — where it **can** live

| Place | Decision |
|-------|----------|
| auth / catalog / cart / order domain services | **Never** |
| Optional **BFF** for Admin or Customer UI aggregation | **Allowed later** |

GraphQL only aggregates existing REST/gRPC backends. It is not the system of record.

### 1.4 Kafka — async only

| Use | Decision |
|-----|----------|
| OrderPlaced, PaymentCompleted, DeliveryAssigned, UserRegistered | **Kafka** |
| “Get my address now” / “Get product price now” | **Not Kafka** — use gRPC/REST sync |

### 1.5 Realtime (later)

| Need | Decision |
|------|----------|
| Live order / rider ETA push | **SSE** first; **WebSocket** if bidirectional |

### 1.6 One-line policy

> **External = REST + JWT. Internal sync = gRPC. Async = Kafka. GraphQL = optional BFF only. No sticky sessions.**

---

## 2. Datastores (polyglot, fixed)

| Store | Role |
|-------|------|
| **PostgreSQL** | Source of truth per service (`auth_db`, `catalog_db`, `user_db`, …) |
| **Valkey** (Redis-compatible OSS) | Cache, rate limits, cart hot state, geo, idempotency, auth hot path |
| **OpenSearch** | Product/store search & filters (later) |
| **MinIO** | Images / objects (later) |
| **Kafka** | Event log (not a query DB) |

**Not default:** MongoDB (use Postgres JSONB if a flexible field is needed).  
**Neon today** = PostgreSQL wire protocol; schemas stay portable to self-hosted PG.

### 2.1 Database per service

| Service | Database |
|---------|----------|
| auth-service | `auth_db` |
| catalog-service | `catalog_db` |
| user-service | `user_db` |
| cart-service | `cart_db` (+ Valkey) |
| order-service | `order_db` |
| payment-service | `payment_db` |
| delivery-service | `delivery_db` |
| rider-auth / rider | `rider_auth_db` / `rider_db` |
| refund-service | `refund_db` |

No shared tables across services. Link by **UUIDs** (`userId`, `storeId`, `orderId`, …).

### 2.2 CAP split

| Flow | Priority | Store bias |
|------|----------|------------|
| Browse catalog | Availability | Valkey cache + PG (replicas later) |
| Cart | Availability | Valkey primary hot path + PG durability |
| Auth login / refresh durability | Consistency | **Postgres** SoT; Valkey for speed/RL/revoke |
| Checkout / payment / refund | Consistency | Postgres + idempotency keys in Valkey |
| Notify / rider geo | Availability | Kafka + Valkey GEO |

---

## 3. Valkey / Redis usage (including auth)

Valkey is **first-class infrastructure**, not cart-only.

| Service | Keys / use |
|---------|------------|
| **api-gateway** | Rate limit `rl:ip:*`, `rl:user:*` |
| **auth-service** | Login/IP fail counters; optional access `jti` blacklist; optional refresh session allowlist; **Postgres remains SoT for refresh token hashes** |
| **catalog-service** | Cache active stores + `store:{id}:products` (short TTL; invalidate on admin writes) |
| **user-service** | Cache profile / default address |
| **cart-service** | Active `cart:{userId}:{storeId}` |
| **order / payment** | Idempotency `idem:*` |
| **delivery** | Rider geo `geo:riders` |
| **notification** | Dedupe / cooldown |

**Forbidden:** store password hashes only in Valkey; sticky HTTP sessions.

---

## 4. Load balancing

| Tier | Technique |
|------|-----------|
| CDN | Static / images (MinIO fronted later) |
| L4 | NLB across edge proxies when multi-node |
| L7 edge | **Nginx** — TLS, rate limit, reverse proxy |
| Gateway pool | Round-robin / least-conn across N gateway replicas |
| Services | K8s Service / Spring `lb://` when discovery exists; until then direct `host:port` |
| DB | Primary + read replicas for catalog (scale phase) |
| Sticky sessions | **Forbidden** |

Health checks: `/actuator/health`.

---

## 5. Resilience (every sync hop)

| Pattern | Rule |
|---------|------|
| Timeouts / deadlines | Required on gateway→service and gRPC calls |
| Retry | Idempotent GETs / safe RPCs only — **never** blind retry on pay |
| Circuit breaker | Gateway + critical gRPC clients (Resilience4j) |
| Bulkhead | Isolate payment/order pools |
| Idempotency | Valkey/DB keys on order & payment |

---

## 6. Identity & actors

| Actor | Auth system | Role claim |
|-------|-------------|------------|
| Customer | `auth-service` | `CUSTOMER` |
| Admin | `auth-service` | `ADMIN` |
| Rider | `rider-auth-service` (separate) | `RIDER` |

Admin **monitors** customers, riders, sales, reviews, refunds, deliveries via `/api/v1/admin/**` — not by putting `RIDER` on the customer `User` table.

---

## 7. Commerce rule

**One shop → one cart → one payment → one order.**  
Cross-shop shopping = separate carts/payments/orders.

---

## 8. Phased introduction (implement as we go)

| Phase | Deliver | Infra introduced |
|-------|---------|------------------|
| 1–3 | auth, gateway, catalog | Postgres per DB, REST, JWT *(done)* |
| **3c** | Valkey upgrades on auth / gateway / catalog | Valkey container + RL / cache / auth hot path |
| 4 | user-service | `user_db`, REST via GW; prepare for gRPC GetAddress |
| 5 | cart-service | Valkey carts + **first gRPC** → catalog |
| 6 | order + payment | gRPC to cart/user/pay; idempotency; PSP adapter |
| 7 | notification | **Kafka** |
| 8 | rider + delivery | Valkey geo + OSRM/Nominatim |
| 9 | search | OpenSearch |
| 10 | media | MinIO |
| 11 | scale-out | Nginx LB, N replicas, CB everywhere |
| 12 | observability | Prometheus, Grafana, Loki, OTel |
| Optional | GraphQL BFF | UI aggregation only |

---

## 9. Open-source–first map

| Concern | Choice |
|---------|--------|
| Edge / LB | Nginx, HAProxy / Envoy |
| Gateway | Spring Cloud Gateway |
| DB | PostgreSQL |
| Cache | Valkey |
| Events | Apache Kafka |
| Objects | MinIO |
| Search | OpenSearch |
| Geo | Nominatim + OSRM / GraphHopper |
| Metrics | Prometheus, Grafana, Loki, Jaeger |
| Orchestration | Docker Compose → k3s / Kubernetes |

External adapters only where unavoidable: **payment PSP** (Stripe/Razorpay), optional **Google** login.

---

## 10. Decision log

| ID | Decision | Status |
|----|----------|--------|
| ADR-001 | Public API = REST + JWT | Accepted |
| ADR-002 | Internal sync = gRPC | Accepted |
| ADR-003 | Async = Kafka | Accepted |
| ADR-004 | GraphQL = BFF only, never domain core | Accepted |
| ADR-005 | Postgres DB per service | Accepted |
| ADR-006 | Valkey for cache/RL/cart/geo/idempotency/auth hot path | Accepted |
| ADR-007 | Refresh tokens durable in Postgres; Valkey assists revoke/RL | Accepted |
| ADR-008 | No sticky sessions | Accepted |
| ADR-009 | Rider auth separate from customer auth | Accepted |
| ADR-010 | Per-store cart and payment | Accepted |
