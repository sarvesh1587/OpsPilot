# Milestone 1 walkthrough: error handling + designing the identity schema

Is milestone mein do kaam hue: (1) ek professional error format jo poori API use karegi, aur
(2) tenants/users ka schema **paper pe** design kiya, before writing any entity. Real teams design first,
because changing a table after data exists is 10x harder than changing a document.

---

## Part A: Centralized error handling

### Problem
Without a global handler, Spring returns different shapes for different errors: sometimes an HTML page,
sometimes `{"timestamp","status","error","path"}`, sometimes an empty body (our old 403). Frontend ko har
case alag handle karna padta. Plus a raw exception message can leak internals ("db password is ...").

### Files

| File | Responsibility |
|------|----------------|
| `common/exception/ErrorCode.java` | Enum of stable codes, each tied to an HTTP status |
| `OpsPilotException.java` | Abstract base for exceptions WE throw on purpose |
| `ResourceNotFoundException` / `ConflictException` / `BusinessRuleViolationException` | 404 / 409 / 422 |
| `GlobalExceptionHandler.java` | Converts every exception into one JSON format |
| `SecurityConfig.java` | Sends 401/403 from the security filters into the same handler |

### Key code, line by line

```java
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
```
- `@RestControllerAdvice` = "yeh class saare controllers ke exceptions pakdegi aur JSON return karegi".
- `extends ResponseEntityExceptionHandler`: Spring ki ready-made class jo ~15 framework exceptions (bad JSON,
  wrong HTTP method, missing parameter...) already handle karti hai. Hum sirf apne fields add karte hain
  (`handleExceptionInternal` override). Reuse > rewrite.

```java
@ExceptionHandler(OpsPilotException.class)
ProblemDetail handleOpsPilotException(OpsPilotException ex, HttpServletRequest request) {
    return problem(ex.getErrorCode(), ex.getMessage(), request.getRequestURI());
}
```
One method handles ALL our exceptions, because each exception carries its own `ErrorCode` (which knows its
HTTP status). Naya exception type banana ho? Just add an enum value and a subclass. Handler ko touch nahi karna
(Open/Closed principle, a real use of SOLID, not decoration).

```java
@ExceptionHandler(Exception.class)
ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
    log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
    return problem(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred", ...);
}
```
Full stack trace **log** mein (for us), generic message **client** ko. Test `unexpectedExceptionHidesInternalDetails`
proves the secret text never reaches the response.

```java
@ExceptionHandler(DataIntegrityViolationException.class)
```
Safety net for race conditions: two requests create organization "coolair" at the same moment, both pass the
"does it exist?" check, the DB UNIQUE constraint stops the second one. We return 409 instead of a scary 500.

### Why security errors needed special wiring
Request ka flow: `Filter chain (Spring Security) → DispatcherServlet → Controller`.
`@RestControllerAdvice` only sees exceptions from the controller side. Security rejects the request **before**
the controller, so the advice never saw it. That's why the old 403 had an empty body.

```java
.authenticationEntryPoint((request, response, ex) ->
        exceptionResolver.resolveException(request, response, null, ex))
```
We hand the security exception to Spring MVC's `HandlerExceptionResolver`, which calls our advice. Ab 401/403
bhi same JSON format mein aate hain. Also notice: an anonymous request now gets **401** (who are you?) instead
of 403 (I know you, but no). That's the semantically correct code.

### Why 404 for another tenant's record (not 403)?
If tenant A asks for `/customers/{id-of-tenant-B}` and we answer 403, we just confirmed "this ID exists
somewhere". 404 reveals nothing. Interview point: **don't leak existence across tenants**.

### Slice test vs full test
- `FoundationIntegrationTest` = `@SpringBootTest`: full app + real PostgreSQL. Slow (~8 s) but realistic.
- `GlobalExceptionHandlerTest` = `@WebMvcTest`: only the web layer, no DB. Fast. A tiny controller **inside
  the test** throws each error. Production code mein koi fake endpoint nahi gaya.

---

## Part B: Schema design (read `docs/DATABASE_DESIGN.md` alongside)

### Concepts you must be able to explain

1. **Partial unique index**
   ```sql
   CREATE UNIQUE INDEX uq_users_tenant_email   ON users (tenant_id, email) WHERE tenant_id IS NOT NULL;
   CREATE UNIQUE INDEX uq_users_platform_email ON users (email)            WHERE tenant_id IS NULL;
   ```
   Your decision: email unique **per organization**. Simple `UNIQUE(tenant_id, email)` would fail for
   SUPER_ADMINs, kyunki SQL mein `NULL = NULL` true nahi hota. So two NULL-tenant rows with the same email would
   both be allowed. Two partial indexes solve both cases. (Verified on real PostgreSQL.)

2. **CHECK constraint as a business invariant**
   ```sql
   CHECK ((role = 'SUPER_ADMIN') = (tenant_id IS NULL))
   ```
   Read it as: "is super admin" must equal "has no tenant". ADMIN without tenant → rejected. SUPER_ADMIN inside a
   tenant → rejected. Java mein bug ho tab bhi DB galat data save nahi hone dega.

3. **Composite foreign key** (`UNIQUE (tenant_id, id)` + `FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id)`)
   The heart of multi-tenant safety at the DB level. Section 5 of the design doc shows the example.

4. **UUIDv7 vs BIGINT** (D-013): guessable IDs, index locality, ID known before insert.

5. **Optimistic locking** (`version` column): two managers edit the same tenant; the second save gets 409 instead
   of silently overwriting the first.

---

## Practice tasks

**Task 1 (design thinking):** Should we add our own `ForbiddenOperationException`, or is Spring Security's
`ACCESS_DENIED` enough? Write 3-4 lines in your own words: when would a service throw its own exception, and when
should we rely on `@PreAuthorize`? Hint: think about "a technician may update only jobs assigned to them".

**Task 2 (SQL, hands-on):** Start Postgres, open `psql`
(`docker exec -it opspilot-postgres psql -U opspilot -d opspilot`), create a scratch database, paste the
draft DDL from DATABASE_DESIGN.md section 4, and try to break it:
- insert the same email twice in one tenant,
- insert an ADMIN with `tenant_id = NULL`,
- insert a tenant with code `Cool_Air`.
Read each error message and match it to the constraint name. Then `DROP DATABASE` your scratch DB.

**Task 3 (review, most important):** Read DATABASE_DESIGN.md and API_DOCUMENTATION.md as if you were the
team lead. Find one thing you would change or one question you'd ask. There's no wrong answer; this is how
design reviews work in real companies.

---

## Part C: From design to code (after your approval)

### `V2__create_tenants_and_users.sql`
Exactly the approved DDL. Flyway runs it once and records it; from now on it is **frozen**. Any change = `V3__...`.

### `common/persistence/BaseEntity.java`

```java
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {
    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @CreatedDate private Instant createdAt;
    @LastModifiedDate private Instant updatedAt;
    @CreatedBy private UUID createdBy;
    @LastModifiedBy private UUID updatedBy;
    @Version private Long version;
```
- `@MappedSuperclass`: fields copy ho jaate hain har child table mein. Koi `base_entity` table nahi banti.
- `@UuidGenerator(VERSION_7)`: Hibernate saves se pehle UUIDv7 bana deta hai (D-013). Test checks `id.version() == 7`.
- `@CreatedDate` etc. are filled by `AuditingEntityListener`, switched on by `JpaAuditingConfig`.
  `createdBy` stays null until login exists; Milestone 2 plugs in the user id from the JWT.
- `@Version`: optimistic locking. Hibernate runs `UPDATE ... WHERE id = ? AND version = 3`. If someone else already
  made it 4, zero rows update and Hibernate throws. We'll map that to `409 CONFLICT`.

**equals/hashCode (interview favourite):**
```java
return id != null && id.equals(that.id);   // equals: same DB row
return Hibernate.getClass(this).hashCode(); // hashCode: constant per class
```
Why not Lombok `@Data`/`@EqualsAndHashCode` on entities? Because (1) they compare **all fields**, so a lazy
collection gets loaded just to compare; (2) hashCode changes when `id` goes from null to a value on save, and an
object put in a `HashSet` before saving becomes "unfindable". So we only use `@Getter` on entities.

### `Tenant` and `User` entities: no public setters

```java
public static User createTenantUser(UUID tenantId, String email, String passwordHash, String fullName, UserRole role) {
    Objects.requireNonNull(tenantId, "tenantId is required for tenant users");
    if (role.isPlatformRole()) throw new IllegalArgumentException("SUPER_ADMIN cannot belong to a tenant");
    return new User(tenantId, email, passwordHash, fullName, role);
}
```
Setters hote toh koi bhi `user.setRole(SUPER_ADMIN)` kar deta on a tenant user. Factory methods + business methods
(`disable()`, `suspend()`, `recordSuccessfulLogin()`) keep the rules in one place. The DB CHECK constraint is the
second safety net: **defence in depth**.

`@NoArgsConstructor(access = PROTECTED)`: JPA ko object banane ke liye no-arg constructor chahiye, but app code
ke liye hidden hai.

`@Enumerated(EnumType.STRING)`: DB mein `'MANAGER'` text store hota hai. Default `ORDINAL` stores 0,1,2...;
enum order badla toh saara data galat ho jaayega.

### Why `UUID tenantId` and not `@ManyToOne Tenant tenant` (D-018)
Tenant ek security boundary hai, navigation nahi. We get tenantId from the token, so saving a record never needs
to load the tenant row. The FK in the database still guarantees it's a real tenant.

### `UserRepository`: derived queries
```java
Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);
```
Spring Data reads the method name and writes `SELECT ... WHERE id = ? AND tenant_id = ?` for you. Test
`userOfAnotherTenantIsInvisibleThroughTenantScopedLookup` is our **first cross-tenant isolation test**.
Notice the warning comment: inherited `findById(id)` is NOT tenant-scoped. Milestone 3 decides how to make that
mistake impossible, not just "remember not to do it".

### `@DataJpaTest` with real PostgreSQL
```java
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
```
- Only JPA layer starts; each test is rolled back automatically.
- `Replace.NONE`: "don't swap my DB for H2".
- `saveAndFlush`: normal `save` may delay the INSERT until commit (which never happens: rollback!). Flush forces
  the SQL now, so constraint violations show up inside the test.

## Practice task for Part C

Add `findAllByTenantIdAndRole(UUID tenantId, UserRole role, Pageable pageable)` returning `Page<User>` to
`UserRepository` ("list technicians of my organization"), and write a test in `IdentityPersistenceTest` proving
that technicians of `liftco` never appear when listing for `coolair`. Which existing index makes this query fast?
