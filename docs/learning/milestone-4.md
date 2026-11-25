# Milestone 4 walkthrough: ADMIN manages employees

Ab Priya (CoolAir ki ADMIN) apni team khud manage kar sakti hai:

```
Priya --POST /users {Sunil, TECHNICIAN}--> Sunil INVITED + one-time link
Sunil --POST /invitations/accept--> ACTIVE --> login
Priya --GET /users?role=TECHNICIAN--> only CoolAir staff
Priya --POST /users/{id}/disable--> DISABLED + all of Sunil's sessions revoked
```

---

## 1. The repository that cannot forget the tenant

```java
interface TenantUserRepository extends Repository<User, UUID> {
    User save(User user);
    User saveAndFlush(User user);
    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);
    ...
}
```
- `Repository` (not `JpaRepository`) = **khaali interface**. Sirf wahi methods exist karte hain jo humne likhe.
  So `users.findById(id)` likhoge toh **compile error**. Tenant bhoolna impossible ho jaata hai (D-023).
- `findByIdAndTenantId`: Spring Data method name se SQL banata hai:
  `where id = ? and tenant_id = ?`. Agar id LiftCo ka hai aur tenant CoolAir ka, toh result empty → **404**.

**Interview line:** "We return 404, not 403, for another tenant's resource, so an attacker can't even learn that the
id exists."

```java
UUID tenantId = currentUserProvider.require().requireTenantId();
```
Tenant hamesha **JWT se** aata hai. Request body mein `tenantId` field hi nahi hai, toh koi bhej bhi de toh ignore.
`requireTenantId()` SUPER_ADMIN token (jisme tenant null hai) ko yahin rok deta hai.

---

## 2. Search with optional filters

```java
@Query("""
    select u from User u
    where u.tenantId = :tenantId and u.role in :roles
      and (:role is null or u.role = :role)
      and (:status is null or u.status = :status)""")
Page<User> searchEmployees(...);
```
`(:role is null or ...)` trick: filter nahi bheja toh condition hamesha true. Ek hi query mein 4 combinations.
`u.role in :roles` ensures CUSTOMER logins (Milestone 5) kabhi employee list mein nahi aayenge.

---

## 3. Business rules: no self-lockout

```java
if (user.getId().equals(caller.userId())) {
    throw new BusinessRuleViolationException("You cannot disable your own account");
}
```
Socho Priya galti se khud ko disable kar de, aur woh akeli ADMIN ho. Ab CoolAir ko koi manage nahi kar sakta.
Isliye rules (D-025):
1. Khud ko disable nahi kar sakte, apna role nahi badal sakte.
2. Organization mein **kam se kam ek ACTIVE ADMIN** hamesha rahega.

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select u from User u where u.tenantId = :tenantId and u.role = ADMIN and u.status = ACTIVE")
List<User> lockActiveAdmins(UUID tenantId);
```
**Race condition:** CoolAir mein 2 admins, A aur B. Same second mein A, B ko disable karta hai aur B, A ko.
Bina lock ke dono check karte "doosra admin hai? haan" → dono disable → zero admins.
`PESSIMISTIC_WRITE` = `SELECT ... FOR UPDATE`. Doosri request wait karti hai, phir dekhti hai ki sirf ek admin bacha
hai, aur 422 milta hai.

**422 vs 409 vs 400:**
- `400`: request ka format galat (role = CUSTOMER, sort = passwordHash).
- `409`: state conflict (email already exists, stale version).
- `422`: request sahi hai, but business rule allow nahi karta (last admin).

---

## 4. Disable → sessions revoked, via an event

```java
user.disable();
events.publishEvent(new UserDeactivatedEvent(user.getId(), tenantId));
```
```java
// auth module
@EventListener
void onUserDeactivated(UserDeactivatedEvent event) {
    refreshTokens.revokeAllForUser(event.userId(), clock.instant());
}
```
- `user` module ko pata hi nahi ki refresh tokens exist karte hain. Woh bas announce karta hai "user disabled".
  `auth` module react karta hai. Yeh **loose coupling** hai (D-026).
- Plain `@EventListener` **same thread, same transaction** mein chalta hai. Agar revoke fail hua toh disable bhi
  rollback. `@TransactionalEventListener(AFTER_COMMIT)` mein disable commit ho jaata aur revoke fail ho sakta tha.
- Access token (15 min) turant band nahi hota, yeh JWT ka known trade-off hai. Interview mein bolo: "short expiry +
  refresh revocation; for instant kill we'd add a token denylist in Redis".

---

## 5. Optimistic locking and a bug the tests caught

Har update `version` bhejta hai. Agar Ravi ne page 5 minute pehle khola aur beech mein Priya ne change kiya, Ravi ka
`version` purana hai → `409`, "Reload and try again". Silent overwrite nahi hota.

**Bug jo test ne pakda:** pehle tests `version: 0` bhej rahe the aur 409 aa raha tha. Kyun? Login `lastLoginAt` update
karta hai, jo bhi `@Version` badha deta hai. Lesson: test fail ho toh pehle samjho *kyun*, test ko "fix" karke pass mat
karao. Doosra bug: response mein purana version aa raha tha, kyunki Hibernate version **flush** pe badhata hai.
`saveAndFlush` se ab naya version return hota hai.

---

## 6. Cross-tenant test (the most important test)

```java
mockMvc.perform(put(lalitPath).header("Authorization", priyaToken) ... "role":"ADMIN")
       .andExpect(status().isNotFound());
User unchanged = userRepository.findById(lalit.getId()).orElseThrow();
assertThat(unchanged.getRole()).isEqualTo(UserRole.TECHNICIAN);
```
Sirf status code check karna kaafi nahi; **DB mein verify** karo ki kuch nahi badla.

---

## Practice tasks (try before looking at the code)

1. **Easy:** `GET /api/v1/users?status=INVITED` ka test likho: Priya ek employee invite kare, phir list mein sirf woh dikhe.
2. **Medium:** "Revoke invitation" endpoint design karo (`DELETE /api/v1/users/{id}/invitation`). Kaunsa status code? INVITED
   user ka kya hona chahiye? Pehle API contract likho, phir code.
3. **Think:** Agar MANAGER ko technicians invite karne dena ho (but ADMIN nahi), toh kahan aur kaise check lagaoge?

## Interview questions

- How do you prevent one tenant from reading another tenant's data? (JWT tenant + scoped repository + composite FKs + tests)
- Why 404 instead of 403 for cross-tenant ids?
- Explain a race condition you prevented and how (last-admin + `FOR UPDATE`).
- Pessimistic vs optimistic locking: when each? (`@Version` for user edits, row lock for the invariant check)
- `@EventListener` vs `@TransactionalEventListener`?
