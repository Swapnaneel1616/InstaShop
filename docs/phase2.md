# Phase 2 — API Gateway + Edge JWT

**Status:** Done  
**Service:** `api-gateway` (`com.instashop.gateway`)  
**Port:** `8080`  
**Upstream:** `auth-service` `:8081`  
**Goal:** Single entry for clients; route auth traffic; validate access JWTs at the edge; keep hybrid refresh public through the gateway.  
**Out of scope:** Nginx (later), catalog routes (Phase 3), Kafka, service discovery.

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
  PG[(Neon auth_db)]

  Client -->|HTTP :8080| GW
  GW -->|proxy /api/v1/auth/**| Auth
  Auth --> PG
```

Clients should call **gateway** (`:8080`), not auth directly, once Phase 2 is in use.

### 2.2 Hybrid auth at the edge

| Token | Where validated | State |
|-------|-----------------|--------|
| Access JWT | Gateway `JwtDecoder` + auth `JwtAuthFilter` | Stateless signature check |
| Refresh token | Auth only (`RefreshTokenService` + DB) | Stateful session row |

Gateway does **not** talk to Redis/DB for sessions. Refresh stays on auth-service.

### 2.3 What exists vs later

| Component | Phase 2 | Later |
|-----------|---------|--------|
| api-gateway | Yes | More routes |
| Auth routed via gateway | Yes | — |
| Catalog routes | Phase 3 | — |
| Nginx | No | Optional last |
| Eureka / lb:// | No | Optional later |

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

app.jwt.secret: ${JWT_SECRET}
```

Property prefix for Boot 4 / Cloud 2025 WebMVC gateway:  
`spring.cloud.gateway.server.webmvc.*`

### 3.3 Security rules (gateway)

| Path | Access |
|------|--------|
| `/api/v1/auth/register` | permitAll |
| `/api/v1/auth/login` | permitAll |
| `/api/v1/auth/google` | permitAll |
| `/api/v1/auth/refresh` | permitAll |
| `/api/v1/auth/logout` | permitAll |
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

---

## 8. Ops notes

- Start order: Neon reachable → **auth :8081** → **gateway :8080**  
- Auth still owns Postgres; gateway is stateless  
- **Nginx** deferred until multiple services + TLS edge are needed  

---

## 9. Next

**Phase 3 (in progress):** `catalog-service` — Store / Product / StoreProduct on Neon `catalog_db`, then add gateway routes for `/api/v1/stores/**` and `/api/v1/products/**`.

See Phase 1: [`docs/phase1.md`](phase1.md).
