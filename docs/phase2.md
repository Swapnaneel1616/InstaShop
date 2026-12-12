# Phase 2 — API Gateway + Edge JWT

**Status:** Done  
**Service:** `api-gateway` (`com.instashop.gateway`)  
**Port:** `8080`  
**Upstream:** `auth-service` `:8081`  
**Goal:** Single entry for clients; route auth traffic; validate access JWTs at the edge; keep hybrid refresh public through the gateway.  
**Out of scope (at Phase 2 cut):** Nginx, Kafka, service discovery.  
**Later (Phase 3, done):** catalog route `/api/v1/stores/**` — see [`phase3.md`](phase3.md).

---

## 1. Phase objective (delivered)

- Spring Cloud **Gateway Server WebMVC** (`spring-cloud-starter-gateway-server-webmvc`)  
- Route `Path=/api/v1/auth/**` → `http://localhost:8081`  
- **OAuth2 Resource Server** + custom `JwtDecoder` (HS256, same `JWT_SECRET` as auth)  
- Public paths: register, login, google, refresh, logout, actuator health  
- Protected paths: `/me`, `/logout-all`, and any other non-public route  
- Stateless security (no sticky sessions)  
- Hybrid refresh/logout already implemented on auth-service; gateway permits those paths  

---

## 2. HLD — High Level Design

### 2.1 Context

```mermaid
flowchart LR
  Client[Client / Postman]
  GW[api-gateway :8080]
  Auth[auth-service :8081]
  Cat[catalog-service :8082]
  PG[(Neon auth_db)]
  CDB[(Neon catalog_db)]

  Client -->|HTTP :8080| GW
  GW -->|/api/v1/auth/**| Auth
  GW -->|/api/v1/stores/**| Cat
  Auth --> PG
  Cat --> CDB
```

Clients should call **gateway** (`:8080`), not services directly. Catalog route was added in Phase 3.

### 2.2 Hybrid auth at the edge

| Token | Where validated | State |
|-------|-----------------|--------|
| Access JWT | Gateway `JwtDecoder` + auth `JwtAuthFilter` | Stateless signature check |
| Refresh token | Auth only (`RefreshTokenService` + **Postgres**) | Stateful session row |

Gateway does **not** own refresh sessions. Refresh durability stays on auth-service + `auth_db`.

**Phase 3c:** Gateway **does** use **Valkey** for edge **rate limiting** (and optionally shared blacklist checks). That is not “session stickiness.”

### 2.3 Protocols at the gateway

| Hop | Protocol |
|-----|----------|
| Client → gateway | **REST + JWT** |
| Gateway → auth / catalog / future services | **REST** (ingress) |
| Service ↔ service (cart→catalog, …) | **gRPC** (not via gateway) |
| Async | **Kafka** (not via gateway) |

See [`architecture-decisions.md`](architecture-decisions.md).

### 2.4 What exists vs later

| Component | Phase 2 | Later |
|-----------|---------|--------|
| api-gateway | Yes | More routes |
| Auth routed via gateway | Yes | — |
| Catalog routes | Phase 3 (done) | — |
| Valkey rate limit on gateway | Phase 3c | `rl:ip:*`, `rl:user:*` |
| Route timeouts / CB | Phase 3c / hardening | Resilience4j |
| user-service routes | Phase 4 | — |
| Nginx LB (RR / least-conn) | No | Multi-replica deploy |
| Eureka / `lb://` | No | When discovery exists |
| Sticky sessions | **Never** | Forbidden |

---

## 3. LLD — Low Level Design

### 3.1 Package structure

```text
com.instashop.gateway
├── ApiGatewayApplication.java
└── config
    ├── JwtConfig.java
    └── SecurityConfig.java
```

Routing is YAML-only for Phase 2 (no Java route beans).

### 3.2 Gateway config (`application.yaml`)

```yaml
server.port: 8080

spring.cloud.gateway.server.webmvc.routes:
  - id: auth-service
    uri: http://localhost:8081
    predicates:
      - Path=/api/v1/auth/**
  - id: catalog-service
    uri: http://localhost:8082
    predicates:
      - Path=/api/v1/stores/**

app.jwt.secret: ${JWT_SECRET}
```

Property prefix for Boot 4 / Cloud 2025 WebMVC gateway:  
`spring.cloud.gateway.server.webmvc.*`

Do **not** leave an empty `spring.security.oauth2.resourceserver.jwt:` stub in YAML — use `JwtConfig` + `app.jwt.secret` only.

### 3.3 Security rules (gateway)

| Path | Access |
|------|--------|
| `/api/v1/auth/register` | permitAll |
| `/api/v1/auth/login` | permitAll |
| `/api/v1/auth/google` | permitAll |
| `/api/v1/auth/refresh` | permitAll |
| `/api/v1/auth/logout` | permitAll |
| `/api/v1/stores/**` | permitAll (Phase 3) |
| `/actuator/health`, `/info` | permitAll |
| OPTIONS `/**` | permitAll |
| Everything else (e.g. `/me`, `/logout-all`) | authenticated (JWT) |

### 3.4 `JwtConfig`

- Builds `NimbusJwtDecoder` with HMAC-SHA256 secret from `app.jwt.secret`  
- Must match auth-service `JWT_SECRET` exactly  

### 3.5 Env (IntelliJ — api-gateway)

| Variable | Purpose |
|----------|---------|
| `JWT_SECRET` | Same value as auth-service |

No DB or Google vars on the gateway.

---

## 4. Runtime flows

### 4.1 Public login via gateway

```mermaid
sequenceDiagram
  actor U as Client
  participant GW as api-gateway :8080
  participant Auth as auth-service :8081

  U->>GW: POST /api/v1/auth/login
  Note over GW: permitAll — no JWT required
  GW->>Auth: proxy
  Auth-->>GW: AuthResponse
  GW-->>U: access + refresh
```

### 4.2 Protected /me via gateway

```mermaid
sequenceDiagram
  actor U as Client
  participant GW as api-gateway :8080
  participant Auth as auth-service :8081

  U->>GW: GET /api/v1/auth/me + Bearer access
  GW->>GW: JwtDecoder verify HS256
  alt invalid / missing
    GW-->>U: 401
  else valid
    GW->>Auth: proxy + Authorization header
    Auth->>Auth: JwtAuthFilter
    Auth-->>U: UserResponse
  end
```

---

## 5. Build checklist (completed)

| Step | Task | Done |
|------|------|------|
| 1 | Scaffold `api-gateway` (Gateway WebMVC + OAuth2 Resource Server + Actuator) | Yes |
| 2 | Route `/api/v1/auth/**` → `:8081` | Yes |
| 3 | `JwtConfig` HS256 decoder | Yes |
| 4 | `SecurityConfig` public vs authenticated | Yes |
| 5 | Align public paths with hybrid refresh/logout | Yes |
| 6 | Shared `JWT_SECRET` with auth | Yes |
| 7 | Smoke: login / me / refresh through `:8080` | Yes |
| 8 | Catalog route + public stores (Phase 3) | Yes |

---

## 6. Dependencies

- `spring-cloud-starter-gateway-server-webmvc`  
- `spring-boot-starter-security-oauth2-resource-server`  
- `spring-boot-starter-actuator`  
- Spring Cloud BOM (e.g. `2025.1.x`)  

**Not used:** `spring-boot-starter-web` as a separate choice conflict — WebMVC gateway brings servlet stack. No Lombok required.

---

## 7. Acceptance criteria

- [x] Gateway listens on **8080**  
- [x] `POST http://localhost:8080/api/v1/auth/login` reaches auth  
- [x] `GET /api/v1/auth/me` without token → **401** at gateway  
- [x] `GET /api/v1/auth/me` with valid Bearer → user JSON  
- [x] `POST /api/v1/auth/refresh` works through gateway  
- [x] Same `JWT_SECRET` as auth-service  
- [x] `/actuator/health` on gateway is UP  
- [x] `GET /api/v1/stores` through `:8080` reaches catalog (Phase 3)  

---

## 8. Ops notes

- Start order: Neon → **Valkey** (after 3c) → **auth :8081** → **catalog :8082** → **gateway :8080**  
- Auth / catalog own their DBs; gateway is stateless for JWT (no sticky sessions)  
- **Nginx** LB in front of N gateways when deploying multi-instance  
- Edge rate limits: Valkey (Phase 3c)  

---

## 9. Valkey upgrade (Phase 3c — planned)

| Use | Purpose |
|-----|---------|
| Rate limit by IP / user | Protect auth login and public catalog from abuse |
| Optional shared JWT blacklist lookup | Align with auth logout kill-switch |
| Route timeouts | Fail fast to downstream |

LB later: Nginx → round-robin / least-conn → gateway replicas → `/actuator/health`.

---

## 10. Next

**Phase 3 (done):** [`phase3.md`](phase3.md) — catalog-service.  
**Phase 3c (next infra):** Valkey on gateway + auth + catalog.  
**Phase 4 (next service):** `user-service` — profile + addresses.  
**Architecture law:** [`architecture-decisions.md`](architecture-decisions.md).

See Phase 1: [`phase1.md`](phase1.md).
