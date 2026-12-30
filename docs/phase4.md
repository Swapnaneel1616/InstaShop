# Phase 4 — User Service

**Status:** Code complete, testing pending  
**Service:** `user-service` (`com.instashop.user_service`)  
**Port:** `8083` (bound to `127.0.0.1` in development)  
**Database:** Neon PostgreSQL — `user_db`  
**Gateway:** `Path=/api/v1/users/**` → `http://127.0.0.1:8083` (login required)  
**Goal:** Store the logged-in customer's profile and delivery addresses.  
**Out of scope (at Phase 4 cut):** Login and passwords (auth-service), rider profiles, admin user management, gRPC access for order-service.  
**Decisions:** D-069 → D-079 in [`decisions.md`](decisions.md).

---

## 1. Phase objective

- Standalone **user-service** with its own database, `user_db`
- JWT verification inside the service, in addition to the gateway
- Customer identity taken only from the token
- Profile API: read and update the caller's own profile
- Address API: list, add, update, delete, and set a default address
- Every address query scoped to the caller
- Address writes serialised per user so limits hold under concurrent requests
- Routed through **api-gateway :8080** with login required

---

## 2. HLD — High Level Design

### 2.1 Context

```mermaid
flowchart LR
  Client[Client / Postman]
  GW[api-gateway :8080]
  Auth[auth-service :8081]
  User[user-service :8083]
  DB[(Neon user_db)]

  Client -->|login| GW
  GW --> Auth
  Client -->|/api/v1/users/** + Bearer JWT| GW
  GW -->|/api/v1/users/**| User
  User --> DB
```

user-service does not call auth-service. It verifies the JWT signature with the shared `JWT_SECRET` and reads the user from the token.

### 2.2 Ownership

| Data | Owner |
|------|-------|
| Email, password hash, Google ID, role | auth-service (`auth_db`) |
| Profile name and phone | user-service (`user_db`) |
| Delivery addresses | user-service (`user_db`) |
| Address used for an order | order-service, as a snapshot taken at checkout (Phase 6) |

### 2.3 Protocols

- Clients: **REST + JSON + JWT** through the gateway.
- Phase 6: order-service will read a delivery address from user-service over **gRPC**.

---

## 3. LLD — Low Level Design

### 3.1 Package structure

```text
com.instashop.user_service
├── UserServiceApplication.java
├── config
│   ├── JwtConfig.java
│   └── SecurityConfig.java
├── controller
│   ├── AddressController.java
│   └── UserController.java
├── dto
│   ├── AddressRequest.java
│   ├── AddressResponse.java
│   ├── ApiError.java
│   ├── UpdateProfileRequest.java
│   └── UserProfileResponse.java
├── entity
│   ├── Address.java
│   └── UserProfile.java
├── exception
│   ├── ApiException.java
│   └── GlobalExceptionHandler.java
├── repository
│   ├── AddressRepository.java
│   └── UserProfileRepository.java
└── service
    ├── AddressService.java
    └── UserProfileService.java
```

### 3.2 Data model

```mermaid
erDiagram
  USER_PROFILE {
    uuid user_id PK
    string name
    string phone
    timestamptz created_at
    timestamptz updated_at
  }
  ADDRESS {
    uuid id PK
    uuid user_id
    string label
    string line1
    string line2
    string city
    string state
    string postal_code
    string country
    boolean default_address
    timestamptz created_at
    timestamptz updated_at
  }
  USER_PROFILE ||--o{ ADDRESS : has
```

`user_id` is the same UUID as `users.id` in `auth_db`. The link between the tables is by value; there is no database foreign key. Index: `idx_addresses_user` on `addresses.user_id`.

### 3.3 API surface

All `/api/v1/users/**` endpoints require `Authorization: Bearer <accessToken>`.

| Method | Path | Description | Status |
|--------|------|-------------|--------|
| GET | `/api/v1/users/me` | Own profile, created on first use | Built |
| PUT | `/api/v1/users/me` | Replace name and phone | Built |
| GET | `/api/v1/users/me/addresses` | List own addresses, oldest first | Built |
| POST | `/api/v1/users/me/addresses` | Add an address (201) | Built |
| PUT | `/api/v1/users/me/addresses/{id}` | Update an own address | Built |
| DELETE | `/api/v1/users/me/addresses/{id}` | Delete an own address (204) | Built |
| PUT | `/api/v1/users/me/addresses/{id}/default` | Make an own address the default (no body) | Built |
| GET | `/actuator/health`, `/actuator/info` | Health, public | Built |

Profile update body:

```json
{
  "name": "Alex",
  "phone": "+1 555 123 4567"
}
```

- `name`: required, up to 200 characters.
- `phone`: optional, up to 20 characters. Omitting it clears the stored phone.

Address body for `POST` and `PUT`:

```json
{
  "label": "Home",
  "line1": "123 Main St",
  "line2": "Apt 4B",
  "city": "Toronto",
  "state": "ON",
  "postalCode": "M5V 2T6",
  "country": "Canada"
}
```

| Field | Required | Max length |
|-------|----------|------------|
| `label` | Yes | 40 |
| `line1` | Yes | 200 |
| `line2` | No | 200 |
| `city` | Yes | 100 |
| `state` | No | 100 |
| `postalCode` | Yes | 20 |
| `country` | Yes | 60 |

Values are trimmed. A blank or omitted optional field is stored as `null`, so leaving it out of a `PUT` clears it. The response adds `id`, `defaultAddress`, `createdAt`, and `updatedAt`. The body accepts neither a user ID nor a default flag.

### 3.4 Business rules

- The user ID comes from the JWT subject. The email comes from the `email` claim.
- A missing profile is created with `insert ... on conflict (user_id) do nothing`, so simultaneous first requests create only one row. The starting name is the text before `@` in the email.
- An address is found with `findByIdAndUserId`. Another customer's address returns **404**.
- Each user with at least one address has exactly one default address.
- The first address becomes the default. Later addresses start as non-default.
- Setting a new default clears the flag on all of the user's other addresses.
- Deleting the default address makes the oldest remaining address the default.
- Each user can store at most 10 addresses. The 11th returns **409**.
- Every address write first takes a pessimistic write lock on the caller's `user_profiles` row, creating that row if needed. Writes from the same user run one at a time; other users are unaffected. Listing takes no lock.

### 3.5 Class responsibilities

| Class | Responsibility |
|-------|----------------|
| `JwtConfig` | HS256 token decoder using `JWT_SECRET` |
| `SecurityConfig` | Stateless security; only actuator health and info are public |
| `UserController` | Profile endpoints; reads identity from the JWT |
| `AddressController` | Address endpoints; reads identity from the JWT |
| `UserProfileService` | Load or create the profile, update it, take the per-user lock |
| `AddressService` | Address rules: ownership, limit, default handling |
| `UserProfileRepository` | Profile storage, race-safe creation, and row lock |
| `AddressRepository` | Address queries scoped by user |
| `GlobalExceptionHandler` | Standard `ApiError` responses |

### 3.6 Errors

| Case | Status |
|------|--------|
| Missing or invalid token | 401 |
| Invalid field values (response lists each field) | 400 |
| Missing or malformed JSON body | 400 |
| Address ID is not a valid UUID | 400 |
| Address not found for this user | 404 |
| Wrong HTTP method | 405 |
| Address limit of 10 reached | 409 |
| Unexpected failure | 500, details only in the server log |

### 3.7 Config / env

| Variable | Purpose |
|----------|---------|
| `DB_HOST` | Neon pooler host |
| `DB_USER` | DB role |
| `DB_PASSWORD` | DB password |
| `JWT_SECRET` | Same secret as auth-service and the gateway |

URL: `jdbc:postgresql://${DB_HOST}/user_db?sslmode=require`

---

## 4. How it works (runtime)

```mermaid
sequenceDiagram
  actor U as Client
  participant GW as api-gateway :8080
  participant US as user-service :8083
  participant DB as user_db

  U->>GW: GET /api/v1/users/me + Bearer
  GW->>GW: Verify JWT
  GW->>US: Forward
  US->>US: Verify JWT, read userId and email
  US->>DB: Find profile by userId
  alt Profile missing
    US->>DB: Insert on conflict do nothing
    US->>DB: Read the profile
  end
  US-->>U: UserProfileResponse

  U->>GW: PUT /api/v1/users/me + Bearer
  GW->>US: Forward
  US->>US: Validate body
  US->>DB: Update name and phone
  US-->>U: UserProfileResponse
```

Adding an address:

```mermaid
sequenceDiagram
  actor U as Client
  participant GW as api-gateway :8080
  participant US as user-service :8083
  participant DB as user_db

  U->>GW: POST /api/v1/users/me/addresses + Bearer
  GW->>GW: Verify JWT
  GW->>US: Forward
  US->>US: Verify JWT, validate body
  US->>DB: Begin transaction, lock profile row
  US->>DB: Count the user's addresses
  alt 10 addresses already
    US->>DB: Roll back, release lock
    US-->>U: 409 Conflict
  else Below the limit
    US->>DB: Insert address (default if first)
    US->>DB: Commit, release lock
    US-->>U: 201 AddressResponse
  end
```

A second address write from the same user waits at the lock until the first transaction ends.

---

## 5. Gateway changes

```yaml
- id: user-service
  uri: http://127.0.0.1:8083
  predicates:
    - Path=/api/v1/users/**
```

No new gateway security rule is needed. Every path that is not explicitly public already requires a login.

---

## 6. Build checklist

| Step | Task | Done |
|------|------|------|
| 1 | Scaffold user-service | Yes |
| 2 | Neon `user_db` + `application.yaml` | Yes |
| 3 | JWT verification | Yes |
| 4 | Entities + repositories | Yes |
| 5 | Profile DTOs, errors, service, controller | Yes |
| 6 | Test profile API | Pending |
| 7 | Address endpoints and rules | Yes |
| 8 | Gateway route | Yes |
| 9 | End-to-end test via `:8080` | Pending |

---

## 7. Acceptance criteria

- [x] user-service boots on **8083** against Neon `user_db`
- [x] A request without a token returns **401**
- [ ] First `GET /api/v1/users/me` creates one profile; later calls return the same one
- [ ] `PUT /api/v1/users/me` updates name and phone; invalid input returns **400**
- [ ] Addresses can be listed, added, updated, deleted, and set as default
- [ ] One customer cannot access another's addresses (**404**)
- [ ] Only one default address per user; the 11th address is rejected
- [ ] Everything works through the gateway on **`:8080`**

---

## 8. Next

**Phase 5:** cart-service with Redis carts keyed `cart:{userId}:{storeId}` and the first gRPC call, cart → catalog.  
**Phase 6:** order and payment, including gRPC from order-service to user-service for the delivery address.

Architecture: [`architecture-decisions.md`](architecture-decisions.md)  
Decisions: [`decisions.md`](decisions.md)  
See also: [`phase1.md`](phase1.md), [`phase2.md`](phase2.md), [`phase3.md`](phase3.md).
