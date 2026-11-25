# Milestone 2 walkthrough: authentication (JWT + refresh tokens)

Is milestone ke baad tum interview mein confidently bol sakte ho: *"I built stateless JWT authentication with
rotating refresh tokens and reuse detection, multi-tenant aware."* Chalo samjhte hain har piece kyun hai.

---

## 1. The big picture

```
1. POST /auth/login  {organizationCode, email, password}
      -> 200 { accessToken (JWT, 15 min) }  +  Set-Cookie: opspilot_refresh=<random> (HttpOnly, 7 days)

2. Every API call:  Authorization: Bearer <accessToken>
      -> Spring verifies signature + expiry -> knows userId, tenantId, role. No DB lookup needed.

3. Access token expired -> POST /auth/refresh (browser sends the cookie automatically)
      -> old refresh token revoked, new one issued (rotation) + new access token

4. POST /auth/logout -> refresh family revoked, cookie deleted
```

**Why two tokens?** Access token short-lived hai, so if stolen the damage window is 15 min. But users shouldn't
log in every 15 min, so a long-lived refresh token silently gets new access tokens. The refresh token is the
"master key", isliye usse sabse zyada protect karte hain (HttpOnly cookie, hashed in DB, rotated).

**Why "stateless"?** Server koi session memory mein nahi rakhta. Any backend instance can verify a JWT with just
the secret. That's what lets us run 3 instances behind the AWS load balancer later.

---

## 2. Files and responsibilities

| File | Responsibility |
|------|----------------|
| `V3__create_refresh_tokens.sql` | Table for refresh token hashes |
| `auth/AuthProperties.java` | Typed, validated config (`opspilot.auth.*`) |
| `auth/JwtConfig.java` | JWT encoder (create) + decoder (verify) + role-claim converter |
| `auth/AccessTokenService.java` | Builds the JWT claims |
| `auth/RefreshToken*.java` | Entity, repository, service (issue / rotate / revoke) |
| `auth/AuthService.java` | Login rules, refresh rules, me |
| `auth/AuthController.java` | HTTP only: request → service → response + cookie |
| `auth/RefreshTokenCookies.java` | Cookie security attributes in one place |
| `auth/SuperAdminBootstrap.java` | Creates the first SUPER_ADMIN from env vars |
| `common/security/CurrentUser*.java` | "Who is calling?" from the verified JWT |
| `common/config/SecurityConfig.java` | Filter chain, URL rules, role hierarchy, BCrypt |

---

## 3. Key code explained

### 3.1 `AuthProperties`: fail fast
```java
@Validated
@ConfigurationProperties(prefix = "opspilot.auth")
public record AuthProperties(@NotBlank @Size(min = 32) String jwtSecret, ...)
```
`JWT_SECRET` missing ya chhota? App **start hi nahi hogi**. Better than discovering it at the first login in
production. HS256 needs at least 256 bits (32 bytes) of key, warna brute force possible.

### 3.2 `JwtConfig`: we didn't write our own JWT parser
```java
NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
```
Spring Security's resource server does the hard parts: signature check, `exp` check (with 60s clock skew),
issuer check, and rejecting tricks like `"alg": "none"`. **Rule: never hand-roll crypto or token parsing.**

```java
converter.setJwtGrantedAuthoritiesConverter(jwt -> List.of(new SimpleGrantedAuthority("ROLE_" + role)));
```
Claim `"role": "MANAGER"` becomes authority `ROLE_MANAGER`, so `hasRole("MANAGER")` works.

### 3.3 `AccessTokenService`: what's inside our JWT
```java
.subject(user.getId().toString())                      // sub
.claim("role", user.getRole().name())
.claim("tid", user.getTenantId().toString())           // only for tenant users
```
JWT ka payload **encrypted nahi hai**, sirf signed hai. Anyone can base64-decode it (try jwt.io with a local token).
So: no passwords, no personal data; only IDs and role. The signature guarantees nobody **changed** them. That's why
`tid` from the token is trustworthy and `tenantId` from a request body never is.

### 3.4 `AuthService.login`: three security details
```java
static final String INVALID_CREDENTIALS = "Invalid organization code, email or password";
```
**(a) One message for all failures.** Agar "organization not found" alag message hota, attacker list bana leta
ki kaunsi companies OpsPilot use karti hain. Test `everyLoginFailureLooksIdenticalToPreventEnumeration` checks 5 cases.

```java
String hash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
boolean matches = passwordEncoder.matches(rawPassword, hash);
```
**(b) Timing attack defence.** BCrypt takes ~250 ms. If unknown emails returned instantly, an attacker could
measure response time to find real emails. So we always run one BCrypt check, against a dummy hash if needed.

**(c) BCrypt cost 12** (`SecurityConfig`): deliberately slow, so a leaked hash table is expensive to crack.

### 3.5 Refresh token: random value, SHA-256 in DB
```java
byte[] bytes = new byte[32]; secureRandom.nextBytes(bytes);          // 256 random bits
repository.save(new RefreshToken(userId, hash(raw), familyId, ...)); // store only the hash
```
Why SHA-256 here but BCrypt for passwords? Passwords are human-chosen (guessable) so they need a slow hash.
A 256-bit random token can't be guessed; and we must **find** the row by hash, which BCrypt's random salt prevents.

### 3.6 Rotation + reuse detection (the interview star)
```java
@Transactional(noRollbackFor = UnauthenticatedException.class)
public Rotation rotate(String rawToken) {
    RefreshToken current = repository.findByTokenHash(hash(rawToken))...;   // SELECT ... FOR UPDATE
    if (current.isRevoked()) {
        repository.revokeFamily(current.getFamilyId(), now);  // kill the whole chain
        throw new UnauthenticatedException(SESSION_EXPIRED);
    }
    ...
    current.revoke(now);
    String next = issue(current.getUserId(), current.getFamilyId());
```
Story: attacker ne tumhara refresh token chura liya. Either you or the attacker refreshes first; the other one then
presents an **already-revoked** token. That's impossible in normal use, so we revoke the whole family: both get
logged out, the thief loses access. Test `refreshRotatesTheTokenAndDetectsReuse` simulates exactly this.

**`noRollbackFor` is a real-world trap:** Spring rolls back on RuntimeException. Without `noRollbackFor`, the
`revokeFamily` UPDATE would be rolled back when we throw 401, and the protection would silently not work.

**`@Lock(PESSIMISTIC_WRITE)`**: two simultaneous refreshes with the same token wait for each other, so both can't
rotate the same token. (Trade-off with parallel tabs: D-021.)

### 3.7 The cookie
```java
ResponseCookie.from("opspilot_refresh", value)
        .httpOnly(true)      // document.cookie can't read it -> XSS can't steal it
        .secure(true)        // only over HTTPS (localhost counts as secure in browsers)
        .sameSite("Strict")  // other websites can't make the browser send it -> CSRF protection
        .path("/api/v1/auth")// only sent to refresh/logout, not to every API call
```

### 3.8 `SecurityConfig`: URL rules
```java
.requestMatchers("/api/v1/auth/login", ...).permitAll()
.requestMatchers("/api/v1/platform/**").hasRole("SUPER_ADMIN")
.requestMatchers("/api/v1/**").authenticated()
.anyRequest().denyAll()
```
Order matters: first match wins. Role hierarchy `ROLE_ADMIN > ROLE_MANAGER` means an `ADMIN` passes every
`hasRole("MANAGER")` check automatically (D-014).

### 3.9 `CurrentUserProvider`: tenant comes from the token
```java
if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
    return Optional.of(CurrentUser.fromJwt(jwtAuthentication.getToken()));
}
```
From Milestone 3 onwards, every service does `currentUserProvider.require().tenantId()`. Never `request.getTenantId()`.
JPA auditing also uses it now, so `created_by` gets filled automatically.

### 3.10 `SuperAdminBootstrap`: chicken-and-egg
Only SUPER_ADMIN can create organizations, so who creates the first SUPER_ADMIN? Startup runner, from env variables,
**idempotent** (runs every restart, creates only once). Password never touches git. Unit-tested with **Mockito**:
no Spring, no DB, runs in milliseconds.

---

## 4. Three kinds of tests you now have

| Type | Example | Speed | Proves |
|------|---------|-------|--------|
| Unit (Mockito) | `SuperAdminBootstrapTest` | ms | One class's decisions, dependencies faked |
| Slice | `GlobalExceptionHandlerTest`, `IdentityPersistenceTest` | ~1-7 s | One layer (web or JPA) |
| Integration | `AuthIntegrationTest` | ~20 s | Whole flow: HTTP → security → service → PostgreSQL |

Interview line: *"Unit tests for logic, slice tests for one layer, integration tests on real PostgreSQL via
Testcontainers for security-critical flows."*

---

## 5. Try it yourself (Postman or curl)

1. Put `JWT_SECRET` and the two `OPSPILOT_BOOTSTRAP_SUPER_ADMIN_*` values in `.env` and start the backend.
2. `POST /api/v1/platform/auth/login`, copy `accessToken`.
3. Paste the token into https://jwt.io (it's a local dev token, so that's fine). Find `sub`, `role`, `exp`. Notice there is no `tid`. Why?
4. Call `GET /api/v1/auth/me` with and without the `Authorization` header.
5. Change one character of the token and call `/me` again. Which error `code` do you get?

## 6. Practice tasks

**Task 1 (code, small):** Add `POST /api/v1/auth/change-password` `{currentPassword, newPassword}`:
- Bearer token required, `newPassword` at least 12 chars (`@Size`).
- Wrong current password → `401` (which exception class?).
- After a change, revoke **all** of the user's refresh tokens. Hint: you'll need a new repository method.
- Write one integration test. Try it first, then share your code for review.

**Task 2 (thinking):** A tenant gets suspended. Their users' access tokens still work for up to 15 minutes. Write
two options to close that gap and the cost of each. (Hint: one option involves Redis, which is in our approved stack.)
