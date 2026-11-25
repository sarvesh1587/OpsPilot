# API Documentation

Base path for business APIs: `/api/v1`. Business endpoints (auth, tenants, customers, ...) are **pending**.

## Implemented endpoints (Milestone 0)

### `GET /api/v1/system/ping`
Public. Confirms the API is reachable.

```json
200 OK
{ "service": "opspilot-backend", "status": "ok", "timestamp": "2026-11-25T20:29:23.241436012Z" }
```

### `GET /actuator/health`
Public. Overall status plus component details (db, diskSpace) in the `local` profile only.

```json
200 OK
{ "status": "UP", "components": { "db": { "status": "UP" }, ... } }
```

Also `GET /actuator/health/liveness` and `GET /actuator/health/readiness` (for load balancers later).

### Any other URL
`403 Forbidden` (deny by default until authentication exists).

## Conventions (to be finalised in Milestone 1)
- JSON only, camelCase fields, ISO-8601 UTC timestamps.
- One consistent error format via a global `@RestControllerAdvice`.
- List endpoints paginated (`page`, `size`, `sort`).
