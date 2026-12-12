# Phase 1 — Auth Service

**Status:** Done  
**Service:** `auth-service` (`com.instashop.auth_service`)  
**Port:** `8081`  
**Database:** Neon PostgreSQL — `auth_db`  
**Goal:** User identity — register, login (password + Google), JWT access tokens, hybrid refresh sessions, Spring Security, Swagger.  
**Out of scope (at Phase 1 cut):** API Gateway, catalog/cart/order, Kafka, Nginx.  
**Planned upgrade (Phase 3c):** Valkey for login rate-limit, optional access blacklist, revoke assist — see [`architecture-decisions.md`](architecture-decisions.md).

---

## 1. Phase objective (delivered)

- Register with **BCrypt**-hashed passwords  
- Login with email/password  
- Sign in with **Google ID token**  
- Issue short-lived **JWT access** tokens (HS256, shared `JWT_SECRET`)  
- **Hybrid auth:** refresh tokens stored in Postgres (`refresh_sessions`), rotate on refresh, logout / logout-all  
- Protect `/me` and `/logout-all` with Bearer JWT  
- Swagger (**springdoc**) + Actuator health  
- Persist users + sessions in **Neon** `auth_db` (replaces local Docker Postgres)

---

## 2. HLD — High Level Design

### 2.1 Context

```mermaid
flowchart LR
  Client[Client / Postman / Swagger]
  Auth[auth-service :8081]
  PG[(Neon auth_db)]
  VK[(Valkey Phase 3c)]
  Google[Google ID Token verify]

  Client -->|REST JSON + JWT / refresh| Auth
  Auth --> PG
  Auth -.->|RL / blacklist / revoke assist| VK
  Auth -->|verify idToken| Google
```

Direct calls to `:8081` work for Phase 1 testing. Production-style entry is via **api-gateway :8080** (Phase 2). Protocol: **REST** north-south; no public gRPC on auth.

### 2.2 What exists vs later

| Component | Phase 1 | Later |
|-----------|---------|--------|
| auth-service | Yes | Hybrid refresh + roles included |
| Neon `auth_db` | Yes | Postgres = SoT for users + refresh hashes |
| Valkey on auth | Phase 3c | Login RL, fail counters, optional `jti` blacklist |
| api-gateway | Phase 2 (done) | — |
| catalog-service | Phase 3 (done) | — |
| user-service | Phase 4 | Profile + addresses |
| Kafka / Nginx | No | Notify / edge LB later |
| cart / order / payment | No | Later |

### 2.3 Consistency note

Auth register/login/refresh: **consistency first**.  
**Postgres** = source of truth for users and refresh token hashes.  
**Valkey** (Phase 3c) = rate limits, brute-force counters, optional instant access revoke — not a replacement for `refresh_sessions`.

---

## 3. LLD — Low Level Design

### 3.1 Package structure

```text
com.instashop.auth_service
├── AuthServiceApplication.java
├── config
│   ├── SecurityConfig.java
│   └── OpenApiConfig.java
├── controller
│   └── AuthController.java
├── dto
│   ├── RegisterRequest.java
│   ├── LoginRequest.java
│   ├── GoogleLoginRequest.java
│   ├── RefreshRequest.java
│   ├── AuthResponse.java
│   ├── UserResponse.java
│   └── ApiError.java
├── entity
│   ├── User.java
│   └── RefreshSession.java
├── exception
│   ├── ApiException.java
│   └── GlobalExceptionHandler.java
├── repository
│   ├── UserRepository.java
│   └── RefreshSessionRepository.java
├── security
│   └── JwtAuthFilter.java
└── service
    ├── AuthService.java
    ├── JwtService.java
    ├── GoogleTokenService.java
    └── RefreshTokenService.java
```

### 3.2 Data model

```mermaid
erDiagram
  USER {
    uuid id PK
    string email UK
    string password_hash "nullable for Google-only"
    string google_sub UK "nullable"
    string name
    timestamptz created_at
    timestamptz updated_at
  }
  REFRESH_SESSION {
    uuid id PK
    uuid user_id
    string token_hash
    timestamptz expires_at
    boolean revoked
    timestamptz created_at
  }
  USER ||--o{ REFRESH_SESSION : has
```

Refresh token returned to client: `{sessionId}.{rawSecret}`. Only **BCrypt hash** of raw secret is stored.

### 3.3 API surface

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/auth/register` | Public | Create user + access + refresh |
| POST | `/api/v1/auth/login` | Public | Password login + tokens |
| POST | `/api/v1/auth/google` | Public | Google ID token + tokens |
| POST | `/api/v1/auth/refresh` | Public (body: refresh) | New access + rotated refresh |
| POST | `/api/v1/auth/logout` | Public (body: refresh) | Revoke this session |
| POST | `/api/v1/auth/logout-all` | Bearer JWT | Revoke all sessions for user |
| GET | `/api/v1/auth/me` | Bearer JWT | Current user |
| GET | `/swagger-ui.html` | Public | Swagger UI |
| GET | `/actuator/health` | Public | Health |

### 3.4 Auth response shape

```json
{
  "accessToken": "...",
  "refreshToken": "uuid.raw...",
  "tokenType": "Bearer",
  "expiresInSeconds": 900,
  "user": { "id": "...", "email": "...", "name": "..." }
}
```

### 3.5 Class responsibilities

| Class | Responsibility |
|-------|----------------|
| `User` / `RefreshSession` | JPA entities |
| `AuthService` | Register / login / Google / me / refresh / logout |
| `JwtService` | Create & parse access JWT |
| `RefreshTokenService` | Create, validate, rotate, revoke sessions |
| `GoogleTokenService` | Verify Google ID token |
| `JwtAuthFilter` | Bearer → `SecurityContext` (principal = user UUID) |
| `SecurityConfig` | PermitAll vs authenticated + BCrypt bean |
| `AuthController` | HTTP mapping |

### 3.6 Security rules

- Passwords / refresh raw secrets: **BCrypt** via `PasswordEncoder`  
- Session policy: **STATELESS** (no HttpSession)  
- Access JWT: ~15 minutes (`app.jwt.access-token-minutes`)  
- Refresh: ~7 days (`app.refresh.days`), rotatable  
- Public: register, login, google, refresh, logout, swagger, health  
- Protected: `/me`, `/logout-all`

### 3.7 Config / env (IntelliJ)

| Variable | Purpose |
|----------|---------|
| `DB_HOST` | Neon pooler host |
| `DB_USER` | e.g. `neondb_owner` |
| `DB_PASSWORD` | Neon password |
| `JWT_SECRET` | HS256 secret (≥ 32 chars) |
| `GOOGLE_CLIENT_ID` | Google OAuth client id |
| `GOOGLE_CLIENT_SECRET` | Google OAuth client secret |

Datasource URL pattern: `jdbc:postgresql://${DB_HOST}/auth_db?sslmode=require`

---

## 4. Runtime flows

### 4.1 Register / Login → hybrid tokens

```mermaid
sequenceDiagram
  actor U as Client
  participant C as AuthController
  participant S as AuthService
  participant R as RefreshTokenService
  participant DB as Neon auth_db
  participant J as JwtService

  U->>C: POST /register or /login
  C->>S: register/login
  S->>DB: users
  S->>J: generateAccessToken
  S->>R: create refresh session
  R->>DB: refresh_sessions
  S-->>U: AuthResponse access + refresh
```

### 4.2 Refresh

```mermaid
sequenceDiagram
  actor U as Client
  participant S as AuthService
  participant R as RefreshTokenService
  participant DB as Neon auth_db

  U->>S: POST /refresh { refreshToken }
  S->>R: validate + rotate
  R->>DB: revoke old, insert new session
  S-->>U: new access + new refresh
```

### 4.3 /me

Bearer access JWT → `JwtAuthFilter` → `AuthService.me(userId)`.

---

## 5. Build checklist (completed)

| Step | Task | Done |
|------|------|------|
| 1 | Scaffold `auth-service` (Boot 4.x, Java 25) + jjwt, google-api-client, springdoc | Yes |
| 2 | Postgres / Neon `auth_db` | Yes (Neon) |
| 3 | `application.yaml` + env secrets | Yes |
| 4 | `User` + `UserRepository` | Yes |
| 5 | DTOs + exceptions | Yes |
| 6 | `JwtService`, `GoogleTokenService`, `AuthService` | Yes |
| 7 | `JwtAuthFilter`, `SecurityConfig`, `OpenApiConfig` | Yes |
| 8 | `AuthController` | Yes |
| 9 | Hybrid: `RefreshSession`, `RefreshTokenService`, refresh/logout APIs | Yes |
| 10 | E2E via Swagger/Postman | Yes |

---

## 6. Dependencies

- spring-boot-starter-webmvc, validation, security  
- oauth2-client, oauth2-resource-server  
- data-jpa, postgresql  
- actuator, lombok  
- springdoc-openapi-starter-webmvc-ui  
- jjwt-api / jjwt-impl / jjwt-jackson  
- google-api-client  

---

## 7. Acceptance criteria

- [x] `POST /register` creates user; password is BCrypt  
- [x] `POST /login` returns access + refresh  
- [x] `GET /me` with Bearer works; without token → 401  
- [x] `POST /refresh` rotates refresh; old refresh fails  
- [x] `POST /logout` / `logout-all` revoke sessions  
- [x] Swagger UI documents Auth APIs  
- [x] `/actuator/health` UP  
- [x] Google login works with real `GOOGLE_CLIENT_ID`  
- [x] Runs against Neon `auth_db`
- [x] Access JWT / `User` include `role`: `CUSTOMER` \| `ADMIN` (default `CUSTOMER`)

---

## 8. Role claim (added post–Phase 1 / Phase 3b)

Access tokens and `UserResponse` include **`role`**:

| Role | Meaning |
|------|---------|
| `CUSTOMER` | Shopper — default on register / Google |
| `ADMIN` | Ops console — monitor customers, riders, sales, refunds later via admin APIs |

**Riders** use a **separate** `rider-auth-service` later — not a third value on this enum.

`JwtAuthFilter` maps the claim to `ROLE_{role}` authorities.

---

## 9. Valkey upgrade (Phase 3c — planned)

| Use | Key idea | Notes |
|-----|----------|--------|
| Login / IP rate limit | `auth:rl:login:{ip}` | Block brute-force before DB hammering |
| Failed login counter | `auth:login:fail:{email}` | Temporary lockout |
| Access token blacklist | `auth:blacklist:access:{jti}` | Optional instant kill until access TTL |
| Refresh allowlist (optional) | `auth:refresh:allow:{sessionId}` | Faster revoke checks; **DB still durable SoT** |

See [`architecture-decisions.md`](architecture-decisions.md) §3.

---

## 10. Next

**Phase 2 (done):** [`phase2.md`](phase2.md) — API Gateway.  
**Phase 3 (done):** [`phase3.md`](phase3.md) — catalog-service.  
**Phase 3c (next infra):** Valkey on auth / gateway / catalog.  
**Phase 4 (next service):** `user-service` — profile + addresses.  
**Architecture law:** [`architecture-decisions.md`](architecture-decisions.md).
