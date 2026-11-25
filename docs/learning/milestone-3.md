# Milestone 3 walkthrough: tenant onboarding, invitations, pagination

Ab OpsPilot ka pehla real business flow kaam karta hai:

```
SUPER_ADMIN --POST /platform/tenants--> organization + INVITED admin + one-time link
             (copies the link to Priya)
Priya --POST /invitations/accept {token, password}--> ACTIVE
Priya --POST /auth/login {coolair, priya@..., password}--> tokens
```

---

## 1. One transaction for onboarding

```java
@Transactional
public TenantOnboardingResponse create(CreateTenantRequest request) {
    ...
    tenant = tenantRepository.saveAndFlush(tenant);
    InvitationResult invitation = userInvitationService.inviteTenantUser(tenant.getId(), ...);
```
Tenant, user aur invitation **teeno saath save honge ya koi nahi**. Socho: tenant ban gaya but admin creation fail
hua. Ab organization exist karti hai but koi login nahi kar sakta, and the code "coolair" is blocked forever. Ek
`@Transactional` method mein sab rakhne se aisa "half-created" state impossible hai. Test
`duplicateCodeIs409AndNothingIsHalfCreated` proves it.

```java
@Transactional(propagation = Propagation.MANDATORY)
public InvitationResult inviteTenantUser(...)
```
`MANDATORY` = "mujhe sirf kisi existing transaction ke andar call karo, warna exception". It documents and enforces
that inviting is always part of a bigger unit of work. Other options you should know for interviews:
`REQUIRED` (default: join or create), `REQUIRES_NEW` (always a separate transaction, e.g. audit logs that must be saved
even if the main work fails).

**Module boundary:** `TenantService` calls `UserInvitationService` (the user module's public service), never
`UserRepository` directly. Modules talk through services, which keeps a clean split if we ever extract one.

---

## 2. Invitation security, line by line

```java
String rawToken = SecureTokens.generate();                       // 256 random bits
invitationRepository.save(new UserInvitation(..., SecureTokens.sha256(rawToken), ...));
String setupUrl = properties.acceptUrl() + "#token=" + rawToken;
```
- **Only the hash in the DB**, same idea as refresh tokens. A DB leak doesn't give working links.
- **`#token=` (URL fragment)**: browser `#` ke baad wala part kabhi server ko nahi bhejta. So the token never lands
  in nginx/ALB access logs or `Referer` headers. The React page reads it with `window.location.hash`.
- **Single use + 72h expiry**: `isUsable()` checks `acceptedAt`, `revokedAt` and `expiresAt`.
- **Same error for unknown/used/expired** (`INVITATION_INVALID`), same reasoning as login messages.
- **`@Lock(PESSIMISTIC_WRITE)`** on lookup: two simultaneous clicks can't both set a password.

```sql
CHECK (status = 'INVITED' OR password_hash IS NOT NULL)
```
Database rule: password khali sirf INVITED user ka ho sakta hai. Java mein bug ho toh bhi ACTIVE user bina password ke
save nahi hoga.

---

## 3. First composite foreign key

```sql
FOREIGN KEY (tenant_id, user_id) REFERENCES users (tenant_id, id)
```
Normal FK sirf check karta "user_id exists". Composite FK checks "**this user exists IN THIS tenant**". Test
`compositeForeignKeyBlocksCrossTenantInvitation` uses raw SQL (bypassing all Java code) to insert an invitation in
LiftCo for a CoolAir user, and PostgreSQL refuses. That's the "defence in depth" story for interviews: Java checks +
database constraints + tests.

---

## 4. Compile-safe repository (proposed D-023)

```java
interface UserInvitationRepository extends Repository<UserInvitation, UUID> {
    UserInvitation save(UserInvitation invitation);
    Optional<UserInvitation> findByTokenHash(String tokenHash);
}
```
`JpaRepository` gives ~20 free methods including `findById` and `findAll`, which ignore tenants. The bare `Repository`
marker gives **zero** methods; we declare only safe ones. A developer literally can't call `findAll()` on invitations:
it doesn't compile. For customers, assets etc. we'll declare `findByIdAndTenantId(id, tenantId)` and friends.

---

## 5. Pagination done properly

```java
Pageable pageable = Pageables.restrict(requested, Set.of("name", "code", "status", "createdAt"), Sort.by("name"));
```
- **Sort whitelist**: `?sort=version` → 400. Without it, unknown fields become 500 errors, and sorting by hidden fields
  can leak information (sort users by `passwordHash` and you learn something about hashes).
- **Size cap 100**: `?size=5000` silently becomes 100, so one request can't pull the whole table.
- **`PageResponse` record** instead of returning Spring's `Page`: our JSON contract stays stable even if Spring changes.

---

## 6. Optimistic locking in a real endpoint

```java
if (!Objects.equals(tenant.getVersion(), request.version())) {
    throw new ConflictException("Organization was modified by someone else. Reload and try again.");
}
```
Two super admins open the same organization (version 3). A suspends → version 4. B, still looking at version 3,
clicks "activate": we return 409 instead of silently undoing A's decision. The client sends back the `version` it saw.
`@Version` also protects the tiny window between our check and the commit (that case maps to 409 via
`ObjectOptimisticLockingFailureException` in `GlobalExceptionHandler`).

---

## 7. Custom validation annotation

```java
@NotBlank @ValidTimeZone String timeZone
```
`@ValidTimeZone` + `TimeZoneValidator` is how you write your own Bean Validation rule. We accept only region ids like
`Asia/Kolkata`, not offsets like `+05:30`, because offsets don't know about daylight-saving rules (matters for
customers abroad).

---

## 8. Try it (Postman)

1. Platform login (Milestone 2), copy the token.
2. `POST /api/v1/platform/tenants` with the JSON from API_DOCUMENTATION.md section 4. Copy `setupUrl`.
3. Take the part after `#token=`, call `POST /api/v1/invitations/accept` with a 12+ char password.
4. Log in at `/api/v1/auth/login` with `organizationCode`. Then try accepting the same token again.
5. `GET /api/v1/platform/tenants?sort=version`: which error do you get, and why is that good?

## 9. Practice tasks

**Task 1 (code):** Add `POST /api/v1/platform/tenants/{tenantId}/admin-invitation` that re-sends an invitation when the
first one expired:
- 404 if the tenant doesn't exist; 422 (`BusinessRuleViolationException`) if that admin is no longer INVITED.
- Revoke older unused invitations for that user (`revoked_at`), create a new one, return the new `setupUrl`.
- Which repository method will you add to `UserInvitationRepository`, and why must it include `tenantId`?

**Task 2 (thinking):** Our `UserRepository` still extends `JpaRepository` (it has `findById`). Why is that acceptable
for now, and what would you change in Milestone 4 when ADMINs start managing employees?
