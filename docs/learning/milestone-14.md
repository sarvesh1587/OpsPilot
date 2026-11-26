# Milestone 14 walkthrough: hardening, and saying "no" to Redis/Kafka

Roadmap mein likha tha "Redis / Kafka where justified". Is milestone ka sabse important hissa: **justify karna**, aur jab
justification nahi hai toh honestly "abhi nahi" bolna, conditions ke saath (D-045).

Jo bana:
```
attacker --POST /auth/login x5 (wrong)--> 401 401 401 401 401
attacker --POST /auth/login (even right password)--> 429  Retry-After: 900
admin --POST /email-outbox/{id}/retry--> FAILED email back in the queue
```

---

## 1. Brute-force protection

Bina iske koi script din bhar passwords try kar sakti hai. Rule: ek key pe 15 minute mein 5 galat → 15 minute lock.

**Key kya ho?** `"coolair|ravi@coolair.in"`, jo user ne **type kiya**. Kyun nahi "user id"? Kyunki tab sirf real users
lock hote, aur attacker dekh leta "yeh email exist karta hai" (enumeration). Test: unknown email bhi same tarah lock hota hai.

**Table mein email nahi:** `key_hash = SHA-256(key)`. Database leak ho toh bhi "kisne login try kiya" ki list nahi milti.

---

## 2. The REQUIRES_NEW trick

```java
@Transactional                       // AuthService.login
public LoginResult login(...) {
    throttle.checkAllowed(key);
    ...
    if (!allowed) {
        throttle.recordFailure(key);  // @Transactional(propagation = REQUIRES_NEW)
        throw new UnauthenticatedException(...);   // outer transaction ROLLS BACK
    }
```
Agar `recordFailure` usi transaction mein hota, toh exception ke rollback ke saath failure count bhi mit jaata, aur attacker
unlimited try karta! `REQUIRES_NEW` = alag chhota transaction jo turant commit hota hai.

Atomic counter (do servers ek saath galat password):
```sql
INSERT INTO login_throttle (...) VALUES (?, 1, ...)
ON CONFLICT (key_hash) DO UPDATE SET failures = CASE WHEN window_started_at < ? THEN 1 ELSE login_throttle.failures + 1 END
RETURNING failures
```
M7 ke counters aur M10 ke stock jaisa hi pattern: **ek statement, database decide kare.**

---

## 3. A bug in 1 second

Test ne expect kiya `Retry-After: 900`, mila `899`. Kyun? Lock aur check ke beech kuch milliseconds guzre: 899.6 seconds
baaki the, `toSeconds()` ne 899 kar diya. Client 899 ke baad retry karta → abhi bhi locked. Fix: **round up**.
Chhoti cheez, par yahi "off-by-one" bugs production mein irritate karte hain.

---

## 4. Dead letter queue: the human step

M12 mein 5 fails ke baad email FAILED (dead letter). Ab admin SMTP theek karke `POST /email-outbox/{id}/retry` kar sakta
hai: status PENDING, attempts 0. DLQ ka poora loop: **automatic retries → park → human looks → replay.**

---

## 5. Why no Redis, why no Kafka (interview gold)

| Kaam | Abhi kaise | Kab badlega |
|------|-----------|-------------|
| Email queue | PostgreSQL outbox + SKIP LOCKED | doosri service ko events chahiye, ya hazaron emails per minute → Kafka |
| Login throttle | PostgreSQL upsert | har API request pe per-IP rate limit → Redis |
| Reports | live SQL | report > 1 s → index/materialized view, phir Redis cache |

Interview mein "maine Kafka use kiya" se zyada impress karta hai: **"Maine Kafka consider kiya, yeh conditions thi jisme
lagta, mere system mein woh conditions nahi thi, toh PostgreSQL se yeh guarantees li."** Har naya system = run, secure,
backup, monitor karna padta hai.

---

## Practice tasks

1. **Easy:** Admin endpoint `POST /api/v1/users/{id}/unlock-login` jo us user ki key delete kare. (Hint: key org code +
   email se banti hai.)
2. **Medium:** Per-IP limit add karo (100 failed logins/hour per IP). Load balancer ke peeche real IP kaise milega?
   `X-Forwarded-For` pe blindly trust kyun nahi karna?
3. **Think:** Agar API pe har request ka rate limit chahiye (1000 req/min per tenant), toh PostgreSQL kyun nahi aur Redis
   kyun? (Hint: har request pe ek DB write.)

## Interview questions

- How do you protect a login endpoint against brute force without enabling user enumeration?
- What does `REQUIRES_NEW` do? When is it needed?
- What is a dead-letter queue? How does yours work end to end?
- Why didn't you add Redis or Kafka? When would you?
