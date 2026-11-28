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
| `INVITATION_INVALID` | 400 | Invitation link unknown, already used, or expired |
| `INTERNAL_ERROR` | 500 | Bug; details only in server logs |

- **Pagination** (Live since Milestone 3): query `?page=0&size=20&sort=name,asc`; `size` capped at 100; each endpoint lists its sortable fields, others → `400 VALIDATION_FAILED`.

```json
{ "content": [ ... ], "page": { "number": 0, "size": 20, "totalElements": 57, "totalPages": 3 } }
```

## 2. Live endpoints

| Method | Path | Auth | Notes |
|--------|------|------|-------|
| GET | `/api/v1/system/ping` | Public | `{ "service", "status", "timestamp" }` |
| GET | `/actuator/health` (`/liveness`, `/readiness`) | Public | DB details visible only in `local` profile |
| GET | `/livez`, `/readyz` | Public | Probe aliases on the API port (load balancer checks). In `prod` all of `/actuator/**` moves to the management port 8081 |
| GET | `/actuator/prometheus` | Management port only | Prometheus text format; `401` on the API port (D-046). Business counters: D-047 |
| POST | `/api/v1/auth/login` | Public | Section 3 |
| POST | `/api/v1/platform/auth/login` | Public | Section 3 |
| POST | `/api/v1/auth/refresh` | Refresh cookie | Section 3 |
| POST | `/api/v1/auth/logout` | Refresh cookie (optional) | Section 3 |
| GET | `/api/v1/auth/me` | Bearer token | Section 3 |
| PUT | `/api/v1/auth/me/language` | Bearer token | Section 21 |
| GET/POST | `/api/v1/portal/online-payments`, `/api/v1/portal/invoices/{id}/online-payment[/confirm]`, `/api/v1/webhooks/razorpay` | CUSTOMER; webhook public + HMAC | Section 23 |
| GET | `/api/v1/map`, `/api/v1/technician/route`; PUT/GET/DELETE `/api/v1/technician/location` | Bearer (see section 22) | Section 22 |
| POST | `/api/v1/invitations/accept` | Public (token in body) | Section 5 |
| POST/GET/PATCH | `/api/v1/platform/tenants...` | Bearer, SUPER_ADMIN | Section 4 |
| POST/GET/PUT | `/api/v1/users...` | Bearer, ADMIN (reads: MANAGER too) | Section 6 |
| POST/GET/PUT | `/api/v1/customers...` | Bearer, ADMIN or MANAGER | Section 7 |
| GET | `/api/v1/portal/customer` | Bearer, CUSTOMER | Section 7 |
| POST/GET/PUT | `/api/v1/assets...` | Bearer, ADMIN or MANAGER | Section 8 |
| GET | `/api/v1/portal/assets...` | Bearer, CUSTOMER | Section 8 |
| POST/GET | `/api/v1/service-requests...` | Bearer, ADMIN or MANAGER | Section 9 |
| POST/GET | `/api/v1/portal/service-requests...` | Bearer, CUSTOMER | Section 9 |
| POST/GET/PUT/DELETE | `/api/v1/work-orders...` | Bearer, ADMIN or MANAGER | Section 10 |
| GET/POST | `/api/v1/technician/work-orders...` | Bearer, TECHNICIAN | Section 10 |
| GET | `/api/v1/portal/work-orders...` | Bearer, CUSTOMER | Section 10 |
| PUT/POST/GET | `/api/v1/work-orders/{id}/schedule`, `/api/v1/schedule...` | Bearer, ADMIN or MANAGER | Section 11 |
| GET | `/api/v1/technician/schedule` | Bearer, TECHNICIAN | Section 11 |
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
    "tenant": { "id": "0193...", "code": "coolair", "name": "Cool Air Services", "timeZone": "Asia/Kolkata" }
  }
}
```
**Brute-force protection (since Milestone 14, D-044):** 5 failed logins for the same organization code + email within 15
minutes lock that pair for 15 minutes: `429 TOO_MANY_REQUESTS` with a `Retry-After` header (seconds), even with the right
password. Applies to unknown accounts the same way. The platform login is protected the same way per email.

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

### Passwords (Live since Milestone 35, D-072)

`POST /api/v1/auth/password-reset` (public) `{ "organizationCode", "email" }` -> always `202`, empty body, whether or
not the account exists. For an ACTIVE account it queues one email (at most one every 2 minutes per person) with a link
`/reset-password#token=...`, valid once for 1 hour. The token is created when the email is sent and only its hash is stored.

`POST /api/v1/auth/password-reset/confirm` (public) `{ "token", "password" }` -> `204`. Password 12-128 characters.
Unknown, used, replaced or expired link -> `400 PASSWORD_RESET_INVALID` (one answer for all). Every session of that
user is revoked.

`POST /api/v1/auth/password` (signed in) `{ "currentPassword", "newPassword" }` -> `200` with a new session (same body
as login, new refresh cookie). Every other session is revoked. Wrong current password -> `400 WRONG_PASSWORD`; repeated
wrong tries are throttled like logins -> `429`.

### Company sign-up (Live since Milestone 35, D-073)

`GET /api/v1/signup/code-available?code=cool-breeze` (public) -> `{ "code": "cool-breeze", "available": true }`.

`POST /api/v1/signup` (public)
`{ "organizationName", "code", "timeZone", "fullName", "email" }` -> `202 { "code", "message" }`. Creates the
organization and its first ADMIN (status INVITED). The setup link is sent **by email only**, never in the response.
Code taken or reserved -> `409`; bad code format -> `400`. With `opspilot.signup.enabled=false` both endpoints are `404`.

### Rate limit (D-074)
Per client IP, per one-minute window: login, password reset, invitation accept and sign-up together 20 requests,
every other `/api` call 600. Over the limit -> `429 TOO_MANY_REQUESTS` with `Retry-After` (seconds).

## 4. Tenant management (Live since Milestone 3, SUPER_ADMIN only)

### `POST /api/v1/platform/tenants`: register an organization and invite its first ADMIN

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
// 201 Created, Location: /api/v1/platform/tenants/{id}, Cache-Control: no-store
{
  "tenant": {
    "id": "0193...", "code": "coolair", "name": "Cool Air Services", "status": "ACTIVE",
    "timeZone": "Asia/Kolkata", "contactEmail": "office@coolair.in", "contactPhone": "+91-9800000000",
    "createdAt": "2026-11-25T20:50:00Z", "updatedAt": "2026-11-25T20:50:00Z", "version": 0
  },
  "adminInvitation": {
    "userId": "0193...", "email": "priya@coolair.in",
    "setupUrl": "http://localhost:5173/accept-invitation#token=<one-time token>",
    "expiresAt": "2026-11-28T20:50:00Z"
  }
}
```

- `code` is lower-cased; 3-40 letters/digits/hyphens. `timeZone` must be an IANA id. `admin` is required.
- Tenant, INVITED admin user and invitation are created in **one transaction**.
- `setupUrl` appears only in this response (D-022). Errors: `409 CONFLICT` (code taken), `400 VALIDATION_FAILED`
  (field errors use nested names such as `admin.email`).

### `GET /api/v1/platform/tenants?status=ACTIVE&page=0&size=20&sort=name,asc`
`PageResponse<Tenant>`. Sortable: `name` (default), `code`, `status`, `createdAt`.

### `GET /api/v1/platform/tenants/{id}`
`200` tenant, or `404 RESOURCE_NOT_FOUND`.

### `PATCH /api/v1/platform/tenants/{id}/status`

```json
{ "status": "SUSPENDED", "version": 3 }
```
`200` updated tenant (with the new `version`). `409 CONFLICT` if `version` is stale.
Suspending blocks logins and refreshes immediately; already-issued access tokens expire within 15 minutes.

## 5. Invitations (Live since Milestone 3)

### `POST /api/v1/invitations/accept` (public)

```json
{ "token": "<value after #token= in setupUrl>", "password": "at-least-12-characters" }
```
`204 No Content`; the user becomes ACTIVE and can log in. Password: 12-128 characters.

**Invitation emails (since Milestone 18, D-057):** every invitation (new organization admin, employee, customer login,
re-sent invitation) also queues an email to the invited person. The email contains its own one-time link, created when
the email is sent; the `setupUrl` in the API response keeps working as well. Whichever link is used first activates the
account and every other link is then refused. If the person has already set a password when the email is due, the
email is `CANCELLED` instead of sent. With `OPSPILOT_MAIL_MODE=log` (default) nothing is actually delivered.
`400 INVITATION_INVALID` for unknown, used or expired links (same message for all). A link works once.

## 6. Employees (Live since Milestone 4)

Employees are the organization's own staff: `ADMIN`, `MANAGER`, `TECHNICIAN`. The organization is **always** the caller's
(from the JWT, D-023); there is no `tenantId` parameter. A user id from another organization returns `404`, exactly like an
id that doesn't exist. `SUPER_ADMIN` gets `403` here (platform operators don't browse tenant staff).

| Method | Path | Role | Result |
|--------|------|------|--------|
| POST | `/api/v1/users` | ADMIN | `201` employee (INVITED) + one-time setup link |
| GET | `/api/v1/users?role=&status=&page=&size=&sort=` | MANAGER, ADMIN | `PageResponse<Employee>` |
| GET | `/api/v1/users/{id}` | MANAGER, ADMIN | `200` employee |
| PUT | `/api/v1/users/{id}` | ADMIN | `200` employee (name, phone, role) |
| POST | `/api/v1/users/{id}/disable` | ADMIN | `200` employee, sessions revoked |
| POST | `/api/v1/users/{id}/enable` | ADMIN | `200` employee |
| POST | `/api/v1/users/{id}/invitation` | ADMIN | `200` new setup link (old links stop working) |

### Employee

```json
{ "id": "0193...", "fullName": "Tara Singh", "email": "tara@coolair.in", "phone": "+91-9000000000",
  "role": "TECHNICIAN", "status": "ACTIVE", "lastLoginAt": "2026-11-25T09:10:00Z",
  "createdAt": "2026-11-20T10:00:00Z", "version": 2 }
```

### `POST /api/v1/users`

```json
{ "fullName": "Sunil Verma", "email": "sunil@coolair.in", "phone": "+91-9000000000", "role": "TECHNICIAN" }
```
Response (`Cache-Control: no-store`, `Location: /api/v1/users/{id}`):
```json
{ "employee": { "...": "status INVITED" },
  "invitation": { "setupUrl": "http://localhost:5173/accept-invitation#token=<one-time>", "expiresAt": "..." } }
```
The new employee sets a password through `POST /api/v1/invitations/accept` (section 5). Email is lower-cased.
`409 CONFLICT` if the email already exists **in this organization** (the same address may exist in another one, D-012).
`400` for role `CUSTOMER`/`SUPER_ADMIN`.

### `GET /api/v1/users`
Filters `role` and `status` are optional. Sortable: `fullName` (default), `email`, `role`, `status`, `createdAt`.

### `PUT /api/v1/users/{id}`
```json
{ "fullName": "Tara Singh", "phone": null, "role": "MANAGER", "version": 0 }
```
Email can't be changed here (it is the login identity). `409` on a stale `version`.

### `POST /api/v1/users/{id}/disable` and `/enable`
Body `{ "version": 3 }`. Disable works on ACTIVE users, enable on DISABLED users.
Disabling revokes every refresh token of that user in the same transaction, so login and refresh stop immediately;
an access token already issued stays valid until it expires (max 15 minutes).

### Business rules (`422 BUSINESS_RULE_VIOLATION`)
- You can't disable yourself or change your own role (no accidental self-lockout).
- An organization must keep **at least one ACTIVE ADMIN**: demoting or disabling the last one is refused.
- Resend invitation only works while the user is still `INVITED`.

## 7. Customers and customer logins (Live since Milestone 5)

Staff endpoints are for `ADMIN` and `MANAGER` (D-027). The organization always comes from the token; another
organization's customer is `404`. A login is reached only through its own customer, so
`/customers/{A}/logins/{login of B}` is also `404`.

| Method | Path | Result |
|--------|------|--------|
| POST | `/api/v1/customers` | `201` customer |
| GET | `/api/v1/customers?q=&type=&status=&page=&size=&sort=` | `PageResponse<Customer>` |
| GET | `/api/v1/customers/{id}` | `200` customer |
| PUT | `/api/v1/customers/{id}` | `200` customer |
| PUT | `/api/v1/customers/{id}/location` | `200` customer; body `{latitude, longitude, version}`, both null removes the pin (Milestone 40) |
| POST | `/api/v1/customers/{id}/deactivate` | `200`, all its logins locked out |
| POST | `/api/v1/customers/{id}/activate` | `200` (logins stay as they are) |
| GET | `/api/v1/customers/{id}/logins` | `200` list of logins |
| POST | `/api/v1/customers/{id}/logins` | `201` login (INVITED) + one-time setup link |
| POST | `/api/v1/customers/{id}/logins/{userId}/disable` | `200`, sessions revoked |
| POST | `/api/v1/customers/{id}/logins/{userId}/enable` | `200` |
| POST | `/api/v1/customers/{id}/logins/{userId}/invitation` | `200` new setup link |
| GET | `/api/v1/portal/customer` | CUSTOMER only: their own customer |

### Customer

```json
{ "id": "0193...", "type": "BUSINESS", "name": "Hotel Taj", "email": "ops@hoteltaj.in", "phone": "+91-9811111111",
  "addressLine1": "1 MG Road", "addressLine2": null, "city": "Pune", "state": "MH", "postalCode": "411001",
  "countryCode": "IN", "notes": "Gate code 1234", "status": "ACTIVE",
  "createdAt": "...", "updatedAt": "...", "version": 0 }
```
Create (`POST`) takes the same fields without `id`, `status`, audit fields and `version`; only `type` and `name` are required.
`PUT` takes all editable fields plus `version` (full replacement; omitted fields become empty). `email` is lower-cased,
`countryCode` is a 2-letter ISO code (upper-cased). `q` searches inside the name, case-insensitive, and `%`/`_` are matched
literally. Sortable: `name` (default), `type`, `status`, `createdAt`.

### Deactivate / activate
Body `{ "version": 3 }`. Deactivating keeps the customer and its history, disables every ACTIVE login (refresh tokens
revoked in the same transaction) and invalidates open invitation links. Activating does **not** re-enable logins: staff
enable the ones they still trust. While a customer is INACTIVE, inviting, enabling and resending are refused (`422`).

### Customer logins
`POST /logins` body `{ "fullName": "...", "email": "gm@hoteltaj.in", "phone": null }`; role is always CUSTOMER.
Response (`Cache-Control: no-store`):
```json
{ "login": { "id": "...", "fullName": "General Manager", "email": "gm@hoteltaj.in", "phone": null,
             "status": "INVITED", "lastLoginAt": null, "createdAt": "...", "version": 0 },
  "invitation": { "setupUrl": "http://localhost:5173/accept-invitation#token=<one-time>", "expiresAt": "..." } }
```
The person accepts via section 5 and logs in with the normal `POST /api/v1/auth/login`. `409` if the email already exists in
this organization (employees included, D-012). Customer logins never appear in `/api/v1/users`.

### `GET /api/v1/portal/customer` (CUSTOMER)
The caller's own customer, worked out from the token (no id in the URL). Internal `notes` and audit fields are not included.

## 8. Assets (Live since Milestone 6)

Equipment at a customer. Staff endpoints: `ADMIN` and `MANAGER` (same as customers, D-027).

| Method | Path | Result |
|--------|------|--------|
| POST | `/api/v1/assets` | `201` asset |
| GET | `/api/v1/assets?customerId=&status=&category=&q=&page=&size=&sort=` | `PageResponse<Asset>` |
| GET | `/api/v1/assets/{id}` | `200` asset |
| PUT | `/api/v1/assets/{id}` | `200` asset (may move it to another customer) |
| POST | `/api/v1/assets/{id}/retire` | `200` |
| POST | `/api/v1/assets/{id}/reactivate` | `200` |
| GET | `/api/v1/portal/assets` | CUSTOMER: own customer's assets (array, sorted by name) |
| GET | `/api/v1/portal/assets/{id}` | CUSTOMER: one of own assets |

### Asset

```json
{ "id": "0193...", "customer": { "id": "0193...", "name": "Hotel Taj" },
  "name": "Lobby AC 1", "category": "HVAC", "manufacturer": "Daikin", "model": "FTKF50", "serialNumber": "SN-100",
  "installedOn": "2025-01-10", "warrantyExpiresOn": "2027-01-09", "location": "Ground floor", "notes": "Internal",
  "status": "ACTIVE", "createdAt": "...", "updatedAt": "...", "version": 0 }
```
Create body: `customerId`, `name`, `category` (required) and the optional fields above. `PUT` adds `version` (full replacement).
Dates are `YYYY-MM-DD`.

- `customerId` must be a customer of **your** organization: another organization's customer id gives `404 RESOURCE_NOT_FOUND`
  (no asset is created). The customer must be ACTIVE to add an asset to it, move one to it or reactivate one (`422`).
- `serialNumber` is unique inside the organization, ignoring case (`409`).
- `warrantyExpiresOn` before `installedOn` is `400`.
- `q` searches name, model and serial number (case-insensitive, `%`/`_` literal). `category` filter is an exact,
  case-insensitive match. Sortable: `name` (default), `category`, `status`, `installedOn`, `warrantyExpiresOn`, `createdAt`.
- Retire / reactivate take `{ "version": n }`. Retired assets stay visible (filter `status=ACTIVE` to hide them).

### Portal
Same fields without `customer`, `notes` and audit fields. An asset of another customer, even in the same organization, is `404`.

## 9. Service requests (Live since Milestone 7)

```
SUBMITTED --approve--> APPROVED   (becomes a work order in Milestone 8)
SUBMITTED --reject---> REJECTED   (reason required, shown to the customer)
SUBMITTED --cancel---> CANCELLED  (customer or staff)
```
Any other transition is `422 BUSINESS_RULE_VIOLATION`. Every change takes the current `version` (`409` if stale).
`reference` (`SR-000042`) is numbered per organization, without gaps.

### Customer portal (CUSTOMER)

| Method | Path | Result |
|--------|------|--------|
| POST | `/api/v1/portal/service-requests` | `201` request |
| GET | `/api/v1/portal/service-requests?status=&page=&size=&sort=` | `PageResponse`, newest first |
| GET | `/api/v1/portal/service-requests/{id}` | `200` |
| POST | `/api/v1/portal/service-requests/{id}/cancel` | `200`, body `{ "version": n }` |

```json
{ "assetId": "0193... or null", "title": "AC leaking", "description": "Water dripping since morning",
  "priority": "HIGH", "preferredDate": "2026-12-01" }
```
Response:
```json
{ "id": "...", "reference": "SR-000001", "asset": { "id": "...", "name": "Lobby AC 1" }, "title": "AC leaking",
  "description": "...", "priority": "HIGH", "status": "SUBMITTED", "preferredDate": "2026-12-01",
  "reviewedAt": null, "rejectionReason": null, "createdAt": "...", "version": 0 }
```
The customer comes from the login. `assetId` must be an ACTIVE asset of **that** customer: another customer's or
organization's asset is `404`, a retired one `422`.

### Staff (ADMIN, MANAGER)

| Method | Path | Result |
|--------|------|--------|
| POST | `/api/v1/service-requests` | `201`: log a request for a customer (phone call); body adds `customerId` |
| GET | `/api/v1/service-requests?customerId=&status=&priority=&q=&page=&size=&sort=` | `PageResponse`, newest first |
| GET | `/api/v1/service-requests/{id}` | `200` |
| POST | `/api/v1/service-requests/{id}/approve` | `{ "version": 0, "priority": "HIGH" }` (priority optional) |
| POST | `/api/v1/service-requests/{id}/reject` | `{ "version": 0, "reason": "..." }` |
| POST | `/api/v1/service-requests/{id}/cancel` | `{ "version": 0 }` |

Staff response adds `customer { id, name }`, `raisedBy`, `reviewedBy`, `updatedAt`. `q` matches the title (contains) or a
reference (`SR-000042`, `sr-42` or `42`). Sortable: `createdAt` (default, descending), `priority`, `status`, `requestNumber`,
`preferredDate`. Logging for an inactive customer is `422`.

## 10. Work orders (Live since Milestone 8)

```
Work order:  OPEN --start--> IN_PROGRESS --complete--> COMPLETED      OPEN | IN_PROGRESS --cancel--> CANCELLED
Assignment:  PENDING --accept--> ACCEPTED      PENDING | ACCEPTED --decline (before start)--> DECLINED
             any --remove (staff)--> REMOVED   DECLINED | REMOVED --assign again--> PENDING
```
Invalid moves are `422`. Finished (COMPLETED/CANCELLED) work orders can't be edited, assigned or cancelled.

### Staff (ADMIN, MANAGER)

| Method | Path | Body / result |
|--------|------|---------------|
| POST | `/api/v1/work-orders/from-service-request` | `{ "serviceRequestId": "...", "technicianIds": [...] }` -> `201` |
| POST | `/api/v1/work-orders` | planned job: `{ "customerId", "assetId", "title", "description", "priority", "technicianIds" }` -> `201` |
| GET | `/api/v1/work-orders?customerId=&status=&technicianId=&q=&page=&size=&sort=` | `PageResponse`, newest first |
| GET | `/api/v1/work-orders/{id}` | `200` |
| PUT | `/api/v1/work-orders/{id}` | `{ "title", "description", "priority", "version" }` |
| POST | `/api/v1/work-orders/{id}/assignments` | `{ "technicianIds": [...] }` (adds) |
| DELETE | `/api/v1/work-orders/{id}/assignments/{technicianId}` | assignment -> REMOVED (history kept), `200` work order |
| POST | `/api/v1/work-orders/{id}/cancel` | `{ "version", "reason" }` |

```json
{ "id": "...", "reference": "WO-000001", "serviceRequest": { "id": "...", "name": "SR-000001" },
  "customer": { "id": "...", "name": "Hotel Taj" },
  "asset": { "id": "...", "name": "Lobby AC 1", "model": null, "serialNumber": null, "location": "Lobby" },
  "title": "AC leaking", "description": "...", "priority": "HIGH", "status": "OPEN",
  "assignments": [ { "technician": { "id": "...", "name": "Tara" }, "status": "PENDING", "declineReason": null,
                     "assignedAt": "...", "respondedAt": null } ],
  "startedAt": null, "completedAt": null, "completionNotes": null, "cancellationReason": null,
  "createdAt": "...", "updatedAt": "...", "version": 0 }
```
- From a request: it must be APPROVED (`422` otherwise) and can have only one work order (`409`). Customer, asset, title,
  description and priority are copied.
- `technicianIds` (max 10) must be ACTIVE TECHNICIANs of your organization: unknown/foreign ids `404`, a non-technician or
  disabled employee `422`, someone already on the job `422`.
- The only ACCEPTED technician of a job IN_PROGRESS can't be removed (`422`).
- `q` matches the title or a reference (`WO-000001`, `wo-1`, `1`). Sortable: `createdAt` (default, desc), `priority`,
  `status`, `workOrderNumber`.

### Technician (TECHNICIAN; "my" = the caller)

| Method | Path | Body |
|--------|------|------|
| GET | `/api/v1/technician/work-orders?status=` | list rows: `id, reference, customerName, assetName, title, priority, status, myAssignment` |
| GET | `/api/v1/technician/work-orders/{id}` | detail incl. customer contact (name, phone, email, address), asset, teammates |
| POST | `/api/v1/technician/work-orders/{id}/accept` | - |
| POST | `/api/v1/technician/work-orders/{id}/decline` | `{ "reason": "..." }` |
| POST | `/api/v1/technician/work-orders/{id}/start` | - (must have accepted) |
| POST | `/api/v1/technician/work-orders/{id}/complete` | `{ "notes": "what was done" }` |

A job is visible only while the caller's assignment is PENDING or ACCEPTED; otherwise `404`. Technician actions need no
`version`: the server locks the work order row, so two technicians pressing "start" together get one `200` and one `422`.

### Customer portal (CUSTOMER)
`GET /api/v1/portal/work-orders?status=` and `GET /api/v1/portal/work-orders/{id}`: `reference`, `serviceRequestReference`,
`asset`, `title`, `status`, `technicians` (names of those who accepted), `startedAt`, `completedAt`, `completionNotes`,
`createdAt`. Only the caller's own customer's work orders.

## 11. Scheduling (Live since Milestone 9)

Times are ISO-8601. Requests may use any offset (`2026-12-01T10:00:00+05:30`); responses are UTC (`...Z`). The UI converts
with the organization's `timeZone`.

| Method | Path | Body / params | Result |
|--------|------|---------------|--------|
| PUT | `/api/v1/work-orders/{id}/schedule` | `{ "start", "end", "version" }` | `200` work order (`scheduledStart`, `scheduledEnd`) |
| POST | `/api/v1/work-orders/{id}/unschedule` | `{ "version" }` | `200` |
| GET | `/api/v1/schedule?from=&to=&technicianId=` | range max 31 days | calendar entries, by start time |
| GET | `/api/v1/schedule/available-technicians?start=&end=` | window max 7 days | `[ { "id", "name" } ]` active technicians free for the whole window |
| GET | `/api/v1/technician/schedule?from=&to=` | TECHNICIAN | own calendar entries |

Calendar entry:
```json
{ "workOrderId": "...", "reference": "WO-000001", "title": "Service visit", "priority": "MEDIUM", "status": "OPEN",
  "customer": { "id": "...", "name": "Hotel Taj" }, "start": "2026-12-01T04:30:00Z", "end": "2026-12-01T06:30:00Z",
  "technicians": [ { "id": "...", "name": "Tara" } ] }
```
Rules:
- A visit is at most 7 days; end after start (`400`). Finished jobs can't be scheduled (`422`). Stale `version` `409`.
- **No double booking**: a technician on the job (PENDING or ACCEPTED) can't have another job overlapping in time. Scheduling
  or assigning that would overlap is `409` with e.g. `"Tara is already booked on WO-000001 at that time"`. Back-to-back is fine.
- Declining, being removed, cancelling or completing frees the technician's time.
- Cancelled jobs don't appear in calendars. `scheduledStart`/`scheduledEnd` also appear in the technician and portal views.

## 12. Inventory (Live since Milestone 10)

Quantities: positive numbers with at most 3 decimals, max 1,000,000 (adjustments are signed). Prices: 2 decimals.

### Staff (ADMIN, MANAGER; rows marked "+T" are also readable by TECHNICIAN)

| Method | Path | Body / params | Result |
|--------|------|---------------|--------|
| POST | `/api/v1/inventory/items` | `{ "sku", "name", "unit", "unitPrice", "reorderLevel"? }` | `201` item. SKU unique per organization ignoring case (`409`) |
| GET | `/api/v1/inventory/items?status=&q=` (+T) | paged; sort `sku,name,unitPrice,status,createdAt` | items |
| GET | `/api/v1/inventory/items/{id}` (+T) | | item |
| PUT | `/api/v1/inventory/items/{id}` | all fields + `status` + `version` | `200`; stale version `409` |
| POST | `/api/v1/inventory/warehouses` | `{ "code", "name", "type": "WAREHOUSE"\|"VAN", "address"? }` | `201`; code unique per organization (`409`) |
| GET | `/api/v1/inventory/warehouses` (+T) | | all warehouses, by name |
| GET | `/api/v1/inventory/warehouses/{id}` (+T) | | warehouse |
| PUT | `/api/v1/inventory/warehouses/{id}` | all fields + `status` + `version` | `200`; deactivating with stock left `422` |
| GET | `/api/v1/inventory/stock?warehouseId=&itemId=&lowStock=` (+T) | paged, by warehouse code then SKU | stock levels |
| POST | `/api/v1/inventory/receipts` | `{ "warehouseId", "itemId", "quantity", "note"? }` | `201` `{ "movements": [...] }` |
| POST | `/api/v1/inventory/adjustments` | `{ "warehouseId", "itemId", "quantityChange", "reason" }` | `201`; reason required |
| POST | `/api/v1/inventory/transfers` | `{ "fromWarehouseId", "toWarehouseId", "itemId", "quantity", "note"? }` | `201` two movements sharing a `transferId` |
| GET | `/api/v1/inventory/movements?itemId=&warehouseId=&workOrderId=&type=` | paged, newest first | ledger rows |
| GET | `/api/v1/work-orders/{id}/parts` | | parts used on the job (below) |

Stock level:
```json
{ "warehouse": { "id": "...", "code": "MAIN", "name": "Main store" }, "item": { "id": "...", "code": "FLT-200", "name": "Filter" },
  "unit": "pcs", "quantity": 1.000, "reorderLevel": 2.000, "lowStock": true, "updatedAt": "..." }
```
Movement: `{ "id", "type", "warehouse", "item", "quantityChange", "balanceAfter", "workOrderId", "transferId", "note",
"createdBy", "createdAt" }`. Types: RECEIPT, ADJUSTMENT, TRANSFER_OUT, TRANSFER_IN, ISSUE_TO_WORK_ORDER, RETURN_FROM_WORK_ORDER.

### Technician (TECHNICIAN, own job only)

| Method | Path | Body | Result |
|--------|------|------|--------|
| GET | `/api/v1/technician/work-orders/{id}/parts` | | parts on the job |
| POST | `/api/v1/technician/work-orders/{id}/parts` | `{ "warehouseId", "itemId", "quantity", "note"? }` | `200` parts on the job |
| POST | `/api/v1/technician/work-orders/{id}/parts/returns` | same | `200`; can't return more than was used (`422`) |

Parts on a job (net = issued minus returned):
```json
{ "workOrderId": "...", "reference": "WO-000001",
  "parts": [ { "item": { "id": "...", "code": "FLT-200", "name": "Filter" }, "unit": "pcs", "quantity": 2.000,
               "unitPrice": 350.50, "lineTotal": 701.00 } ],
  "total": 701.00 }
```
Rules:
- **Not enough stock** is `422` with e.g. `"Not enough stock: 3 available, 9 requested"`. Stock can never go below zero, also
  under concurrent requests.
- Parts can be recorded only by a technician whose assignment is ACCEPTED while the job is IN_PROGRESS (`422` otherwise);
  a technician not on the job gets `404`.
- INACTIVE items or warehouses: receipts, issues and transfers `422`.
- Any id from another organization (item, warehouse, work order) is `404`.

## 12a. Purchasing (Live since Milestone 34, ADMIN and MANAGER)

| Method | Path | Body / params | Result |
|--------|------|---------------|--------|
| POST | `/api/v1/purchasing/suppliers` | `{ "name", "contactName"?, "email"?, "phone"?, "address"?, "taxId"? }` | `201`; name unique per organization ignoring case (`409`) |
| GET | `/api/v1/purchasing/suppliers?status=&q=` | paged; sort `name,status,createdAt` | suppliers |
| GET / PUT | `/api/v1/purchasing/suppliers/{id}` | PUT: all fields + `status` + `version` | supplier |
| POST | `/api/v1/purchasing/orders` | `{ "supplierId", "warehouseId", "currency", "expectedOn"?, "notes"?, "lines": [{ "itemId", "quantity", "unitCost" }] }` | `201` DRAFT order with its number |
| GET | `/api/v1/purchasing/orders?status=&supplierId=&q=` | paged, newest number first; `q` = `PO-000012`, `po-12` or `12` | summaries |
| GET | `/api/v1/purchasing/orders/{id}` | | order with lines (`quantityOrdered`, `quantityReceived`, `remaining`) |
| PUT | `/api/v1/purchasing/orders/{id}` | same as POST + `version` | `200`; only a DRAFT (`422` otherwise) |
| POST | `/api/v1/purchasing/orders/{id}/order` | `{ "version" }` | DRAFT -> ORDERED; inactive supplier `422` |
| POST | `/api/v1/purchasing/orders/{id}/cancel` | `{ "version" }` | DRAFT or ORDERED -> CANCELLED; after goods arrived `422` |
| POST | `/api/v1/purchasing/orders/{id}/receipts` | `{ "lines": [{ "lineId", "quantity" }], "note"? }` | `200` order; one RECEIPT movement per line into the order's warehouse |
| GET | `/api/v1/purchasing/reorder-suggestions?warehouseId=` | | items at or below reorder level per active store (below) |

Rules: an item appears once per order; receiving more than is still to come is `422`; two people booking the same
delivery at the same time can't both pass (row lock on the order); ids from another organization are `404`.

Reorder suggestion: `{ "warehouse", "item", "unit", "quantity", "reorderLevel", "onOrder", "suggested", "lastUnitCost" }`.
`onOrder` = still to arrive on DRAFT/ORDERED/PARTIALLY_RECEIVED orders for that store; `suggested` = 2 x reorder level
minus stock minus on order, rounded up, never below 0. Items with reorder level 0 and vans are not listed.

## 13. Billing (Live since Milestone 11)

Money: 2 decimals, quantities up to 3. The server computes all amounts (D-038).

### Staff (ADMIN, MANAGER)

| Method | Path | Body / params | Result |
|--------|------|---------------|--------|
| POST | `/api/v1/invoices` | `{ "customerId", "currency", "notes"?, "lines"? }` | `201` DRAFT |
| POST | `/api/v1/invoices/from-work-order` | `{ "workOrderId", "currency", "partsTaxRate"?, "notes"?, "lines"? }` | `201` DRAFT with the job's parts as PART lines + given lines. Job not COMPLETED `422`; job already invoiced `409` |
| GET | `/api/v1/invoices?customerId=&status=&q=&overdue=` | `q` = invoice number (`INV-000002`, `inv-2`, `2`); paged, newest first; sort `createdAt,issueDate,dueDate,number,total,status` | summaries |
| GET | `/api/v1/invoices/{id}` | | detail |
| PUT | `/api/v1/invoices/{id}` | `{ "currency", "notes", "lines", "version" }` | `200`; only DRAFT (`422`), stale version `409` |
| POST | `/api/v1/invoices/{id}/issue` | `{ "issueDate", "dueDate", "version" }` | `200` ISSUED with `number`. No lines or zero total `422`; due before issue `400` |
| POST | `/api/v1/invoices/{id}/void` | `{ "reason", "version" }` | `200` VOID; invoices with payments `422` |
| POST | `/api/v1/invoices/{id}/payments` | `{ "amount", "method", "reference"?, "receivedOn", "note"? }` | `201` detail. More than the balance `422`; future date `400` |

Line (request): `{ "kind": "PART"|"LABOUR"|"OTHER", "itemId" (PART only, required), "description", "quantity", "unitPrice", "taxRate"? }`.

Detail:
```json
{ "id": "...", "number": "INV-000001", "status": "PARTIALLY_PAID", "customer": { "id": "...", "name": "Hotel Taj" },
  "workOrder": { "id": "...", "name": "WO-000001" }, "currency": "INR", "issueDate": "2026-11-25", "dueDate": "2026-12-10",
  "subtotal": 1451.00, "taxTotal": 261.18, "total": 1712.18, "amountPaid": 500.00, "balanceDue": 1212.18, "overdue": false,
  "notes": null,
  "lines": [ { "position": 1, "kind": "PART", "itemId": "...", "description": "FLT-200 Filter", "quantity": 2.000,
               "unitPrice": 350.50, "taxRate": 18.00, "lineSubtotal": 701.00, "lineTax": 126.18 } ],
  "payments": [ { "id": "...", "amount": 500.00, "method": "UPI", "reference": "UTR123", "receivedOn": "2026-11-25",
                  "note": null, "recordedAt": "...", "recordedBy": "..." } ],
  "issuedAt": "...", "voidReason": null, "voidedAt": null, "createdAt": "...", "updatedAt": "...", "version": 2 }
```

### Customer portal (CUSTOMER)

| Method | Path | Result |
|--------|------|--------|
| GET | `/api/v1/portal/invoices?status=` | own customer's invoices except drafts: number, status, job reference, dates, total, paid, balance, overdue |
| GET | `/api/v1/portal/invoices/{id}` | same + lines + payments (`amount`, `method`, `reference`, `receivedOn`); other customers' invoices and drafts `404` |

## 14. Notifications (Live since Milestone 12)

Any organization user (ADMIN, MANAGER, TECHNICIAN, CUSTOMER); always the caller's own notifications.

| Method | Path | Result |
|--------|------|--------|
| GET | `/api/v1/notifications?unreadOnly=` | paged, newest first: `{ "id", "type", "title", "body", "link", "createdAt", "readAt" }` |
| GET | `/api/v1/notifications/unread-count` | `{ "unread": 2 }` (for the bell icon) |
| POST | `/api/v1/notifications/{id}/read` | `200` the notification with `readAt`; someone else's id `404` |
| POST | `/api/v1/notifications/read-all` | `204` |
| GET | `/api/v1/email-outbox?status=PENDING\|SENT\|FAILED\|CANCELLED` | ADMIN only, own organization: `{ "id", "recipientId", "toAddress", "subject", "status", "attempts", "nextAttemptAt", "lastError", "sentVia", "sentAt", "createdAt" }` (no body) |
| POST | `/api/v1/email-outbox/{id}/retry` | ADMIN: put a FAILED email back in the queue with 0 attempts; other statuses `422` (since Milestone 14) |

Types: JOB_ASSIGNED, JOB_SCHEDULED, SERVICE_REQUEST_APPROVED, SERVICE_REQUEST_REJECTED, JOB_COMPLETED, INVOICE_ISSUED,
LOW_STOCK. Who gets which: D-042. `link` is a frontend route (always starts with `/`).
Times inside texts are in the organization's time zone, e.g. `scheduled for 1 Dec 2026, 15:30-17:30 (Asia/Kolkata)`
(since Milestone 20; older notifications keep their UTC text). The web app opens `link` under `/app`.

## 15. Reports (Live since Milestone 13)

ADMIN and MANAGER. `from`/`to` (required, `YYYY-MM-DD`, inclusive, at most 366 days) are days in the organization's time
zone. Definitions of every number: D-043. Each response starts with `"period": { "from", "to", "timeZone" }`.

| Method | Path | Content |
|--------|------|---------|
| GET | `/api/v1/reports/operations?from=&to=` | `serviceRequests { received, approved, rejected, avgHoursToReview }`, `workOrders { created, completed, cancelledNow, openNow, inProgressNow, avgHoursOnSite, avgHoursCreatedToCompleted }` |
| GET | `/api/v1/reports/technicians?from=&to=` | `technicians [ { id, name, status, jobsCompleted, avgHoursOnSite, declined, activeJobsNow } ]`, most completed first; only technicians with activity |
| GET | `/api/v1/reports/revenue?from=&to=` | `currencies [ { currency, invoicesIssued, invoiced, tax, collected, months [ { month: "2026-11", invoiced, collected } ] } ]` |
| GET | `/api/v1/reports/receivables` | `{ asOf, timeZone, currencies [ { currency, invoices, outstanding, notDue, days1To30, days31To60, days61To90, over90 } ] }` |
| GET | `/api/v1/reports/inventory?from=&to=` | `warehouses [ { id, code, name, stockValue } ]` (now), `mostUsedParts [ { itemId, sku, name, unit, quantityUsed, valueAtCurrentPrice } ]` (top 10 in the period) |

Averages are `null` when there is nothing to average. Invalid or missing dates `400`; TECHNICIAN/CUSTOMER `403`.

## 17. Organization profile and exports (Live since Milestone 36)

`GET /api/v1/organization` (any organization user) -> `{ code, name, timeZone, contactEmail, contactPhone, address,
taxId, invoiceNote, version }`, always the caller's own organization (from the token).

`PUT /api/v1/organization` (ADMIN) `{ name, contactEmail, contactPhone, address, taxId, invoiceNote, version }` ->
`200` with the profile. Tax number is stored upper-case. Stale `version` -> `409`. MANAGER -> `403`.

Customers (section 7) have a new optional field `taxId` (max 30, stored upper-case), also in the portal's
`/api/v1/portal/customer`.

`GET /api/v1/exports/{name}.csv` (ADMIN, MANAGER), `name` = `customers`, `work-orders`, `invoices` or `stock`.
`200 text/csv;charset=UTF-8` with `Content-Disposition: attachment; filename="<org>-<name>-<date>.csv"`, UTF-8 BOM,
CRLF line ends. Unknown name -> `404`; other roles -> `403`.

## 18. Job photos, files and signatures (Live since Milestone 37)

One path family for every organization role; `AttachmentService` decides what each caller may do (D-078). A job the
caller may not see, an attachment of another job or organization, or an office file asked for by a customer -> `404`.

`GET /api/v1/work-orders/{id}/attachments` -> `[{ id, kind, fileName, contentType, sizeBytes, signedByName,
uploadedBy, uploadedByName, createdAt, canDelete }]`, oldest first. Customers get no `FILE` rows and no
`uploadedByName`.

`POST /api/v1/work-orders/{id}/attachments` (`multipart/form-data`: `file`, `kind` = `PHOTO` | `FILE` | `SIGNATURE`,
`signedByName` for a signature) -> `201` with the row.
- Office (ADMIN, MANAGER): all kinds. Technician on the job (pending or accepted): `PHOTO`, and `SIGNATURE` once the
  job is started. Customers: `404`.
- `400`: empty, over 10 MB, a type that is not JPEG/PNG/WebP (or PDF for `FILE`) judged from the bytes, a photo or
  signature that is not a picture, missing/too long signer name. Over the servlet limit -> `413`.
- `422`: cancelled job, technician sending `FILE`, signature before the job is started, more than 30 photos and files.
- A second `SIGNATURE` replaces the first.

`GET /api/v1/work-orders/{id}/attachments/{attachmentId}/content` -> the bytes with the detected `Content-Type`,
`Content-Disposition: inline` for pictures and `attachment` otherwise, `X-Content-Type-Options: nosniff`,
`Content-Security-Policy: default-src 'none'; sandbox`, `Cache-Control: no-store`.

`DELETE /api/v1/work-orders/{id}/attachments/{attachmentId}` -> `204`. Office: anything. Technician: only their own
photo while the job is open or in progress (else `422`). The file is removed from storage after the commit.

## 19. Quotes (Live since Milestone 38)

Office (ADMIN, MANAGER), D-079:
- `GET /api/v1/quotes?status=&customerId=&q=&page=&size=` -> page of `{ id, reference, customer{id,name}, title,
  status, expired, currency, total, validUntil, createdAt }`, newest first. `q` matches the number, title or customer.
- `GET /api/v1/quotes/{id}` -> `{ id, reference, customer, asset, title, notes, status, expired, currency, validUntil,
  subtotal, taxTotal, total, lines[{position, description, quantity, unitPrice, taxRate, lineSubtotal, lineTax}],
  sentAt, decidedAt, decidedByName, declineReason, workOrder{id,name}, createdAt, version }`.
- `POST /api/v1/quotes` `{ customerId, assetId?, title, notes?, currency, validUntil, lines[1..50]{description,
  quantity, unitPrice, taxRate?} }` -> `201` DRAFT. Inactive customer -> `422`; customer or equipment of another
  organization -> `404`.
- `PUT /api/v1/quotes/{id}` (same body + `version`): drafts only (`422` otherwise), stale version -> `409`.
- `POST /{id}/send` `{version}`: DRAFT -> SENT, `valid until` must not be past (`422`). The customer's logins get a
  notification.
- `POST /{id}/cancel` `{version}`: DRAFT or SENT -> CANCELLED.
- `POST /{id}/work-order` `{version, technicianIds?}`: APPROVED only (`422`), once (`409`) -> the quote with
  `workOrder`.

Customer login (portal): `GET /api/v1/portal/quotes`, `GET /api/v1/portal/quotes/{id}` (never drafts, only its own
company: else `404`), `POST /api/v1/portal/quotes/{id}/approve`, `POST /api/v1/portal/quotes/{id}/decline`
`{reason}`. Only a SENT, not expired quote can be decided (`422` with a message saying why); the office gets a
notification.

## 20. AMC contracts (Live since Milestone 38)

Office (ADMIN, MANAGER):
- `GET /api/v1/contracts?status=&customerId=&page=&size=` -> page of `{ id, reference, customer, title, status,
  intervalMonths, nextVisitDate, endDate, visitsDone }`.
- `GET /api/v1/contracts/{id}` -> `{ id, reference, customer, title, notes, startDate, endDate, intervalMonths,
  firstVisitDate, nextVisitDate, technician, contractValue, currency, status, cancelReason, assets[{id,name}],
  visits[{visitNumber, dueDate, workOrder{id,name}, workOrderStatus}], createdAt, version }`.
- `POST /api/v1/contracts` `{ customerId, title, notes?, startDate, endDate, intervalMonths (1,2,3,4,6,12),
  firstVisitDate? (default startDate, not in the past, inside the period), technicianId?, contractValue?, currency,
  assetIds? (the customer's active equipment) }` -> `201`. Bad dates or interval -> `400`; a non-technician -> `422`.
- `PUT /api/v1/contracts/{id}` `{ title, notes?, technicianId?, contractValue?, assetIds?, version }`: active only.
- `POST /{id}/cancel` `{version, reason}`; `POST /{id}/next-visit` `{version}` creates the next visit job now.

Visit jobs are otherwise created by the server 7 days before they are due (`opspilot.contracts.lead-days`), titled
"AMC visit n: <title>", with the covered equipment in the description and the contract's technician assigned.

Customer login: `GET /api/v1/portal/contracts`, `GET /api/v1/portal/contracts/{id}` (own company only, else `404`).

## 21. Screen language (Live since Milestone 39)

- `PUT /api/v1/auth/me/language` `{ "language": "en" | "hi" }` (any signed-in user, for themselves only) -> the
  current user's summary, now with `language`. Anything else -> `400`.
- `GET /api/v1/auth/me` and the login response's `user` include `language` (default `en`).

## 22. Map, live location, day route (Live since Milestone 40)

Customers now carry `latitude` and `longitude` (null until pinned).
- `PUT /api/v1/customers/{id}/location` (ADMIN, MANAGER) `{ latitude (-90..90) | null, longitude (-180..180) | null,
  version }` -> customer. Only one of the two -> `400`; stale version -> `409`; other organization's customer -> `404`.
- `GET /api/v1/map?date=yyyy-mm-dd` (ADMIN, MANAGER; default today in the organization's zone) ->
  `{ date, timeZone, jobs: [Stop], technicians: [{ id, name, latitude, longitude, accuracyMeters, recordedAt }] }`.
  Jobs: scheduled on that day, not cancelled, in time order. Technicians: active, sharing, position under 12 hours old.
- `Stop` = `{ workOrderId, reference, title, status, priority, scheduledStart, scheduledEnd,
  customer: { id, name, address, phone, latitude, longitude }, technicians: [{id, name}] }` (pending or accepted ones).
- `GET /api/v1/technician/route?date=` (TECHNICIAN) -> `{ date, timeZone, stops: [Stop] }`: only their own visits.
- `PUT /api/v1/technician/location` (TECHNICIAN) `{ latitude, longitude, accuracyMeters? (0..100000) }` ->
  `{ sharing: true, recordedAt }` (server time). Replaces the previous position; nothing else is kept.
- `GET /api/v1/technician/location` -> `{ sharing, recordedAt }`; `DELETE` -> `204`, the position is deleted.

## 23. Online invoice payment, Razorpay TEST mode (Live since Milestone 41)

- `GET /api/v1/portal/online-payments` (CUSTOMER) -> `{ enabled, testMode: true }`.
- `POST /api/v1/portal/invoices/{id}/online-payment` (CUSTOMER, own invoice else `404`) -> `{ keyId, orderId, amount
  (paise), currency: "INR", invoiceReference, customerName, email, phone }`. Off, nothing to pay or not INR -> `422`;
  Razorpay unreachable or refusing -> `502 PAYMENT_PROVIDER_UNAVAILABLE`. The key secret is never returned.
- `POST /api/v1/portal/invoices/{id}/online-payment/confirm` `{ orderId, paymentId, signature }` -> `{ status: PAID |
  REVIEW, invoiceReference }`. Wrong signature -> `400 PAYMENT_SIGNATURE_INVALID`. Repeating it returns the same answer.
- `POST /api/v1/webhooks/razorpay` (no login; header `X-Razorpay-Signature` = HMAC-SHA256 of the raw body with the
  webhook secret, else `400`). Handles `payment.captured` and `order.paid`; others answer `{result: "ignored ..."}`.
- Manual `POST /api/v1/invoices/{id}/payments` with method `ONLINE` -> `400`.
