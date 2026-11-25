# API Documentation

Base path: `/api/v1`. Status legend: **Live** = implemented and tested, **Draft** = contract agreed on paper, not built.

## 1. Conventions (Live from Milestone 1)

- JSON only, `camelCase` fields, timestamps ISO-8601 UTC (`2026-11-25T20:50:00Z`), IDs are UUID strings.
- **Success responses return the resource directly** (no `{success, data}` envelope). The HTTP status code says
  whether it worked. See D-015.
- **Every error** uses RFC 9457 Problem Details plus two fields of ours, `code` and `timestamp`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "One or more fields are invalid",
  "instance": "/api/v1/platform/tenants",
  "code": "VALIDATION_FAILED",
  "timestamp": "2026-11-25T20:50:00Z",
  "errors": [ { "field": "code", "message": "must match \"^[a-z0-9-]+$\"" } ]
}
```

Content type is `application/problem+json`. RFC 9457's `type` field is left out, which per the RFC means `about:blank`.
`errors` appears only for `VALIDATION_FAILED`. Clients must switch on `code`, never on `detail` text.

| `code` | HTTP | When |
|--------|------|------|
| `VALIDATION_FAILED` | 400 | `@Valid` request body failed |
| `MALFORMED_REQUEST` | 400 | Unreadable JSON, wrong parameter type |
| `UNAUTHENTICATED` | 401 | No / invalid / expired token |
| `ACCESS_DENIED` | 403 | Logged in, but role not allowed |
| `RESOURCE_NOT_FOUND` | 404 | Unknown id **or an id belonging to another tenant** (we never reveal it exists) |
| `METHOD_NOT_ALLOWED` | 405 | e.g. `DELETE` on a read-only URL |
| `CONFLICT` | 409 | Duplicate (organization code, email), stale `version` |
| `BUSINESS_RULE_VIOLATION` | 422 | Valid request that breaks a business rule |
| `INTERNAL_ERROR` | 500 | Bug; details only in server logs |

- **Pagination** (Draft, first used in Milestone 3): query `?page=0&size=20&sort=createdAt,desc`, `size` max 100.

```json
{ "content": [ ... ], "page": { "number": 0, "size": 20, "totalElements": 57, "totalPages": 3 } }
```

## 2. Live endpoints

| Method | Path | Auth | Notes |
|--------|------|------|-------|
| GET | `/api/v1/system/ping` | Public | `{ "service", "status", "timestamp" }` |
| GET | `/actuator/health` (`/liveness`, `/readiness`) | Public | DB details visible only in `local` profile |
| POST | `/api/v1/auth/login` | Public | Section 3 |
| POST | `/api/v1/platform/auth/login` | Public | Section 3 |
| POST | `/api/v1/auth/refresh` | Refresh cookie | Section 3 |
| POST | `/api/v1/auth/logout` | Refresh cookie (optional) | Section 3 |
| GET | `/api/v1/auth/me` | Bearer token | Section 3 |
| any | `/api/v1/platform/**` | Bearer, SUPER_ADMIN | `403 ACCESS_DENIED` for other roles |
| any | other `/api/v1/**` | Bearer token | `401 UNAUTHENTICATED` without a valid token |
| any | anything else | - | denied |

## 3. Authentication (Live since Milestone 2)

Tokens: short-lived **access token** (JWT, 15 min) in the response body, kept in memory by React and sent as
`Authorization: Bearer <token>`. Long-lived **refresh token** (7 days) in an `HttpOnly; Secure; SameSite=Strict`
cookie limited to `Path=/api/v1/auth`, so JavaScript (and therefore an XSS attack) can never read it. See D-016.

JWT claims: `iss` (`opspilot`), `sub` (user id), `tid` (tenant id, absent for SUPER_ADMIN), `role`, `jti`, `iat`, `exp`. Signed HS256.
**The tenant used for every data query comes only from `tid` in a verified token.**

### `POST /api/v1/auth/login` (tenant users: ADMIN, MANAGER, TECHNICIAN, CUSTOMER)

```json
// request
{ "organizationCode": "coolair", "email": "ravi@coolair.in", "password": "••••••••" }

// 200 OK  (+ Set-Cookie: opspilot_refresh=...; HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth)
{
  "accessToken": "eyJ...",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": {
    "id": "0193...", "fullName": "Ravi Kumar", "email": "ravi@coolair.in", "role": "MANAGER",
    "tenant": { "id": "0193...", "code": "coolair", "name": "Cool Air Services" }
  }
}
```

Errors: `400 VALIDATION_FAILED`; `401 UNAUTHENTICATED` with the **same message** for wrong organization, wrong email,
wrong password, disabled user or suspended tenant (so attackers can't discover which organizations or emails exist).

### `POST /api/v1/platform/auth/login` (SUPER_ADMIN only)

Same as above without `organizationCode`; `user.tenant` is `null`. Failure message: `Invalid email or password`. A separate URL keeps platform login easy to
rate-limit or IP-restrict on its own later.

### `POST /api/v1/auth/refresh`
No body; reads the refresh cookie. `200` with a new access token and a **rotated** refresh cookie.
Reusing an already-rotated refresh token revokes the whole token family → `401`.

### `POST /api/v1/auth/logout`
Revokes the current refresh token, clears the cookie. `204 No Content`.

### `GET /api/v1/auth/me`
Bearer token required. `200` with the same `user` object as login.

## 4. Draft: Tenant management (Milestone 3, SUPER_ADMIN only)

### `POST /api/v1/platform/tenants`: register an organization and its first ADMIN

```json
// request
{
  "code": "coolair",
  "name": "Cool Air Services",
  "timeZone": "Asia/Kolkata",
  "contactEmail": "office@coolair.in",
  "contactPhone": "+91-9800000000",
  "admin": { "fullName": "Priya Sharma", "email": "priya@coolair.in" }
}
// 201 Created, Location: /api/v1/platform/tenants/{id}
{
  "id": "0193...", "code": "coolair", "name": "Cool Air Services", "status": "ACTIVE",
  "timeZone": "Asia/Kolkata", "contactEmail": "office@coolair.in", "contactPhone": "+91-9800000000",
  "createdAt": "2026-11-25T20:50:00Z", "version": 0
}
```

Tenant and admin user are created in **one transaction** (both or neither).
Errors: `409 CONFLICT` if `code` is taken; `400` for invalid code format or unknown time zone.
How the admin gets a password (invitation link vs temporary password) is decided in Milestone 3.

### `GET /api/v1/platform/tenants?status=ACTIVE&page=0&size=20&sort=name,asc`
Paginated list of tenant summaries.

### `GET /api/v1/platform/tenants/{id}`
`200` tenant, or `404`.

### `PATCH /api/v1/platform/tenants/{id}/status`

```json
{ "status": "SUSPENDED", "version": 3 }
```
`200` updated tenant. `version` gives optimistic locking (`409` if someone else changed it first).
Suspending blocks logins and refreshes immediately; already-issued access tokens die within 15 minutes.
