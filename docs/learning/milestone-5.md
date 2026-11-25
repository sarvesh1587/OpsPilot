# Milestone 5 walkthrough: customers and their logins

Ab CoolAir apne customers manage kar sakta hai, aur customer ke log khud login karke apna account dekh sakte hain:

```
Ravi (MANAGER) --POST /customers {Hotel Taj}--> customer
Ravi --POST /customers/{taj}/logins {gm@hoteltaj.in}--> CUSTOMER login (INVITED) + one-time link
GM --accept + login--> GET /portal/customer --> sirf Hotel Taj
```

---

## 1. Customer vs login: two different things

`customers` = business record (Hotel Taj, Sharma household). `users` (role CUSTOMER) = woh **insaan** jo login karta hai.
Hotel Taj ke 3 log ho sakte hain (GM, accounts, maintenance head), sabka alag password.

```sql
CREATE TABLE customer_users (
    user_id      UUID PRIMARY KEY,         -- one login -> exactly one customer
    tenant_id    UUID NOT NULL,
    customer_id  UUID NOT NULL,
    CONSTRAINT fk_customer_users_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    CONSTRAINT fk_customer_users_user     FOREIGN KEY (tenant_id, user_id)     REFERENCES users (tenant_id, id)
);
```
- `user_id` hi primary key hai, isliye ek login do customers ka nahi ho sakta.
- **Dono FKs mein `tenant_id`** hai. Matlab LiftCo ka user, CoolAir ke customer se link ho hi nahi sakta, chahe Java mein bug ho.
  Test `databaseRejectsLinkingLoginToCustomerOfAnotherOrganization` raw SQL se yeh try karta hai aur PostgreSQL mana karta hai.

**Why not `users.customer_id`?** Identity table (users) ko business module (customer) pe depend nahi karna chahiye, aur
har employee ke liye woh column NULL rehta (D-028).

---

## 2. Modules talking: a public service with MANDATORY

```java
@Transactional
public CustomerLoginInvitationResponse inviteLogin(UUID customerId, InviteCustomerLoginRequest request) {
    UUID tenantId = tenantId();
    requireActive(load(tenantId, customerId));                       // 1. customer exists in MY org & is active
    InvitationResult result = logins.invite(tenantId, request.email(), ...);   // 2. user module creates the login
    links.save(new CustomerUser(result.userId(), tenantId, customerId, ...));  // 3. customer module links it
    ...
}
```
- `customer` module `users` table ko touch nahi karta. Woh `user.CustomerLoginService` (user module ka public API) call karta hai.
- `CustomerLoginService` pe `@Transactional(propagation = MANDATORY)` hai: woh hamesha caller ke transaction mein chalega.
  Agar step 3 fail ho, step 2 bhi rollback. Test `loginEmailMustBeUniqueInsideTheOrganization` check karta hai ki 409 ke
  baad koi aadha-adhoora link nahi bacha.
- Wapas `User` entity nahi milti, sirf `LoginAccount` record (read-only). Doosra module galti se `user.setRole(ADMIN)` nahi kar sakta.

---

## 3. Two levels of isolation: tenant AND customer

```java
private void requireLinked(UUID tenantId, UUID customerId, UUID userId) {
    links.findByUserIdAndTenantId(userId, tenantId)
         .filter(link -> link.getCustomerId().equals(customerId))
         .orElseThrow(() -> new ResourceNotFoundException("Customer login", userId));
}
```
URL hai `/customers/{taj}/logins/{gm}/disable`. Agar koi `/customers/{sharma}/logins/{gm}/disable` bheje, toh link
`gm -> taj` hai, `sharma` nahi, toh **404**. Isse "IDOR" (Insecure Direct Object Reference) bolte hain: URL mein id badal
ke kisi aur ka data chhoona. Interview mein yeh word zaroor bolo.

**Portal mein URL mein id hi nahi hai:**
```java
CustomerUser link = links.findByUserIdAndTenantId(caller.userId(), tenantId) ...
```
`GET /portal/customer`: server JWT ke user id se khud dhoondhta hai ki tum kis customer ke ho. Kuch badalne ko hai hi nahi.

---

## 4. Deactivate a customer = lock out everyone

```java
customer.deactivate();
logins.lockOut(tenantId, loginIds(tenantId, id));
```
`lockOut`: ACTIVE logins → DISABLED + `UserDeactivatedEvent` (M4 ka listener refresh tokens revoke karta hai). INVITED logins
ke open links revoke. Activate karne pe logins **automatically wapas nahi khulte** (ho sakta hai GM ne company chhod di ho).

Alternative tha: har login pe check karo "customer active hai?". Par isse `auth` module ko `customer` module ka pata hona
padta. Humne dependency ulti nahi ki.

---

## 5. Search with LIKE, safely

```java
static String namePattern(String q) {
    String escaped = q.trim().toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
}
```
```sql
lower(c.name) like :namePattern escape '\'
```
- Yeh **SQL injection nahi** hai (value bind parameter hai). Par `%` aur `_` LIKE ke wildcards hain: user "%" search kare
  toh sab customers aa jaate. Escape karke woh literal character ban jaata hai.
- Test pehle galat tareeke se pass ho sakta tha ("50%" search unescaped bhi match karta). Test ko aisa banaya ("%" alone)
  ki bina escape ke **fail** ho. Lesson: test tab useful hai jab woh bug pe fail kare.

---

## 6. Bug: CHAR(2) vs VARCHAR

`country_code CHAR(2)` pe Hibernate schema validation fail hui: DB mein `bpchar`, Hibernate ko `varchar` chahiye tha.
`ddl-auto: validate` ne app start pe hi pakad liya (production mein runtime surprise nahi). Fix: `VARCHAR(2)` + CHECK `^[A-Z]{2}$`.

---

## Practice tasks

1. **Easy:** `GET /api/v1/customers?status=INACTIVE` ka test likho.
2. **Medium:** Customer khud apna phone number update kar sake: `PUT /api/v1/portal/customer/contact`. Kaunse fields allow
   karoge? `notes` kyun nahi? Contract pehle likho.
3. **Think:** Agar ek insaan do customers ke liye kaam karta hai (same email), toh schema kaise badlega? `customer_users` ka
   primary key kya hoga, aur portal ko kaise pata chalega ki abhi kis customer ka data dikhana hai?

## Interview questions

- What is IDOR and how does your API prevent it? (tenant from JWT, link check, no id in portal URL, 404 not 403)
- Why a link table instead of a foreign key column on users?
- How do two modules share one transaction? (`Propagation.MANDATORY`)
- Why escape `%` and `_` in LIKE when you already use bind parameters?
