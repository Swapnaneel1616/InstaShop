# Phase 3 — Catalog Service

**Status:** Done  
**Service:** `catalog-service` (`com.instashop.catalog_service`)  
**Port:** `8082`  
**Database:** Neon PostgreSQL — `catalog_db`  
**Gateway:** `Path=/api/v1/stores/**` → `http://localhost:8082` (public read)  
**Goal:** Multi-store catalog for InstaShop — stores, products, per-store prices.  
**Out of scope (at Phase 3 cut):** Cart, checkout, admin catalog writes, OpenSearch.  
**Planned upgrade (Phase 3c):** Valkey read-through cache for stores/products — see [`architecture-decisions.md`](architecture-decisions.md).

---

## 1. Phase objective (delivered)

- Standalone **catalog-service** with JPA + Postgres  
- Domain: **Store**, **Product**, **StoreProduct** (price/availability per store)  
- Read APIs for store list, store detail, products for a store  
- Seed data branded for **InstaShop** (InstaMart Local, Urban Style)  
- Routed through **api-gateway :8080** without JWT (public browse)  
- Aligned with product rule: user picks a shop first; cart/pay later are per-store  

---

## 2. HLD — High Level Design

### 2.1 Context

```mermaid
flowchart LR
  Client[Client / Postman]
  GW[api-gateway :8080]
  Cat[catalog-service :8082]
  DB[(Neon catalog_db)]
  VK[(Valkey Phase 3c)]

  Client -->|REST GET /api/v1/stores/**| GW
  GW -->|proxy public| Cat
  Cat --> DB
  Cat -.->|read-through cache| VK
```

Auth is **not** called for browse. Customer JWT is used later for cart/order.  
**Public API = REST.** Catalog will expose **gRPC** later for **cart → catalog** internal price checks (not for browsers).

### 2.2 Placement in SuperApp

| Component | Phase 3 |
|-----------|---------|
| catalog-service | Yes |
| Gateway catalog route | Yes |
| auth / roles (`CUSTOMER` / `ADMIN`) | Phase 1 + 3b — independent of catalog |
| user-service | Phase 4 |
| cart / order / pay | Later |
| rider / delivery / admin monitor | Later |

### 2.3 Consistency note

Catalog browse: **availability-first** (public reads + Valkey cache in 3c).  
Postgres `catalog_db` remains **source of truth**. Checkout/payment later remain **consistency-first**.

### 2.4 Protocols

| Hop | Protocol |
|-----|----------|
| Client → gateway → catalog | **REST** |
| cart → catalog (Phase 5) | **gRPC** |
| Search filters (later) | OpenSearch (not Redis-as-search) |

---

## 3. LLD — Low Level Design

### 3.1 Package structure

```text
com.instashop.catalog_service
├── CatalogServiceApplication.java
├── config
│   └── DataSeeder.java
├── controller
│   └── CatalogController.java
├── dto
│   ├── StoreResponse.java
│   ├── StoreProductResponse.java
│   └── ApiError.java
├── entity
│   ├── Store.java
│   ├── Product.java
│   └── StoreProduct.java
├── exception
│   ├── ApiException.java
│   └── GlobalExceptionHandler.java
├── repository
│   ├── StoreRepository.java
│   ├── ProductRepository.java
│   └── StoreProductRepository.java
└── service
    └── CatalogService.java
```

### 3.2 Data model

```mermaid
erDiagram
  STORE {
    uuid id PK
    string name
    string address
    boolean active
    timestamptz created_at
  }
  PRODUCT {
    uuid id PK
    string name
    string category
    string unit
    timestamptz created_at
  }
  STORE_PRODUCT {
    uuid id PK
    uuid store_id
    uuid product_id
    decimal price
    boolean available
  }
  STORE ||--o{ STORE_PRODUCT : sells
  PRODUCT ||--o{ STORE_PRODUCT : priced_at
```

Unique constraint: `(store_id, product_id)`.

| Entity | Role |
|--------|------|
| **Store** | Partner shop under InstaShop |
| **Product** | Shared item definition |
| **StoreProduct** | Price + availability for that item **at** that store |

### 3.3 API surface

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| GET | `/api/v1/stores` | Public | Active stores |
| GET | `/api/v1/stores/{storeId}` | Public | Store detail |
| GET | `/api/v1/stores/{storeId}/products` | Public | Available products + prices for that store |
| GET | `/actuator/health` | Public | Health |

Via gateway: same paths on **`:8080`**.

### 3.4 Class responsibilities

| Class | Responsibility |
|-------|----------------|
| `Store` / `Product` / `StoreProduct` | JPA entities |
| `StoreRepository` | Active store queries |
| `StoreProductRepository` | Products for a store |
| `CatalogService` | List/get store; list products with names/prices |
| `CatalogController` | HTTP mapping |
| `DataSeeder` | First-boot InstaShop sample data |
| `GlobalExceptionHandler` | Consistent API errors |

### 3.5 Seed data (InstaShop)

| Store | Products |
|-------|----------|
| InstaMart Local (`12 Harbor Ave`) | Farm Milk, City Bakery Loaf |
| Urban Style (`88 Fashion Blvd`) | Classic Tee, Slim Jeans |

Seeder runs only when `stores` count is `0`. To re-seed: truncate `store_products`, `products`, `stores` then restart catalog.

### 3.6 Config / env

| Variable | Purpose |
|----------|---------|
| `DB_HOST` | Neon pooler host |
| `DB_USER` | DB role |
| `DB_PASSWORD` | DB password |

URL: `jdbc:postgresql://${DB_HOST}/catalog_db?sslmode=require`  
Port: **8082**. No JWT / Google env on catalog.

---

## 4. How it works (runtime)

```mermaid
sequenceDiagram
  actor U as Client
  participant GW as api-gateway :8080
  participant Cat as catalog :8082
  participant DB as catalog_db

  U->>GW: GET /api/v1/stores
  Note over GW: permitAll — no JWT
  GW->>Cat: proxy
  Cat->>DB: findByActiveTrue
  Cat-->>U: StoreResponse[]

  U->>GW: GET /api/v1/stores/{id}/products
  GW->>Cat: proxy
  Cat->>DB: store_products + products
  Cat-->>U: StoreProductResponse[]
```

1. Client browses shops through the gateway.  
2. Gateway does not require Bearer for `/stores/**`.  
3. Catalog returns per-store prices via `StoreProduct`.  
4. Later phases: cart keyed by `userId + storeId`; one shop cart → one payment.

---

## 5. Gateway changes (Phase 3)

```yaml
- id: catalog-service
  uri: http://localhost:8082
  predicates:
    - Path=/api/v1/stores/**
```

Security: `/api/v1/stores/**` in `permitAll`.

Start order: Neon → **auth :8081** → **catalog :8082** → **gateway :8080**.

---

## 6. Build checklist (completed)

| Step | Task | Done |
|------|------|------|
| 1 | Scaffold catalog-service (WebMVC, JPA, Postgres, Actuator, Lombok) | Yes |
| 2 | Neon `catalog_db` + `application.yaml` | Yes |
| 3 | Entities + repositories | Yes |
| 4 | DTOs, exceptions, `CatalogService`, controller | Yes |
| 5 | InstaShop `DataSeeder` | Yes |
| 6 | Gateway route + permitAll for stores | Yes |
| 7 | Smoke via `:8080` | Yes |

---

## 7. Acceptance criteria

- [x] Catalog boots on **8082** against Neon `catalog_db`  
- [x] `GET /api/v1/stores` returns InstaShop stores  
- [x] `GET /api/v1/stores/{id}` works (`{storeId}` path matches param)  
- [x] `GET /api/v1/stores/{id}/products` returns priced items  
- [x] Same APIs work through gateway **`:8080`** without JWT  
- [x] Auth still works on `:8080` for `/api/v1/auth/**`  

---

## 8. Related upgrades (Phase 3b — auth)

Done alongside / after catalog (not catalog code):

| Item | Notes |
|------|--------|
| JWT / `User.role` | `CUSTOMER` \| `ADMIN` (default `CUSTOMER`) |
| Riders | **Not** in this enum — separate `rider-auth-service` later |
| Admin monitoring | Uses `ROLE_ADMIN` + future `/api/v1/admin/**` across services |

---

## 9. Valkey upgrade (Phase 3c — planned)

| Cache key idea | Data | TTL idea |
|----------------|------|----------|
| `catalog:stores:active` | Active store list | 30–60s |
| `catalog:store:{id}:products` | Priced products for store | 30–60s |

Invalidate (or short TTL) when admin catalog writes exist.  
**Do not** use Valkey as the only copy of catalog data.

---

## 10. Next

**Phase 3c (next infra):** Valkey — catalog cache + auth/gateway RL.  
**Phase 4 (in progress):** [`phase4.md`](phase4.md) — `user-service` — profile + addresses (`user_db`), REST via gateway, JWT required.  
**Phase 5:** cart + Valkey carts + **gRPC → catalog**.  

Architecture law: [`architecture-decisions.md`](architecture-decisions.md).  
See also: [`phase1.md`](phase1.md), [`phase2.md`](phase2.md).
