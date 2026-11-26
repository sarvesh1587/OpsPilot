# Milestone 12 walkthrough: notifications

Ab system logon ko **batata** hai: technician ko naya job, customer ko invoice, manager ko "filter khatam ho raha hai".

```
Ravi assigns Tara to WO-1 ──► same transaction: work_order_assignments + notifications(Tara) + email_outbox(Tara)
                                   commit ✓
EmailDispatcher (every 10 s) ──► SELECT ... FOR UPDATE SKIP LOCKED ──► send ──► SENT (or retry later)
Tara's app ──► GET /notifications/unread-count ──► { "unread": 1 }
```

---

## 1. Events: modules announce facts, they don't call the notifier

```java
// workorder module (knows nothing about notifications)
events.publishEvent(new WorkOrderEvents.TechniciansAssigned(tenantId, id, "WO-000001", title, technicianIds));

// notification module
@EventListener
void on(WorkOrderEvents.TechniciansAssigned e) { notifications.toUsers(e.tenantId(), e.technicianIds(), ...); }
```
Agar WorkOrderService seedha `NotificationService` call karta, toh workorder → notification dependency banti, aur kal
SMS/Slack add karne ke liye workorder badalna padta. Event ke saath: **publisher ko pata hi nahi kaun sun raha hai.**

---

## 2. Transactional outbox (yeh interview ka favourite hai)

Problem: "Save + email bhejo" mein teen cheezein galat ho sakti hain:
1. Email request ke andar bheja, SMTP down → job assign hi fail. 😬
2. Email bheja, phir transaction rollback → customer ko jhootha email.
3. Commit ke baad bhejne wale the, app crash → email kabhi nahi gaya.

Solution: email **bhejo mat, likho**. `email_outbox` table mein ek row, **usi transaction mein**. Commit = dono, rollback =
dono gayab. Test `rolledBackChangeLeavesNoNotification` yahi prove karta hai. Phir ek alag worker outbox padhta hai aur
bhejta hai.

`@EventListener` (plain) publisher ke transaction ke andar chalta hai. `@TransactionalEventListener(AFTER_COMMIT)` commit
ke baad chalta hai: problem 3 wapas aa jaati hai. Isliye plain.

**Kafka kyun nahi?** Ek app, ek database, din mein kuch hundred emails. Outbox already retry aur "kabhi lost nahi" deta hai.
Kafka tab jab doosri services ko yeh events chahiye; tab bhi outbox → Kafka relay lagega. Interview line: **"I didn't add
Kafka because nothing needed it yet; the outbox is the part that guarantees delivery either way."**

---

## 3. SKIP LOCKED: many workers, no double send

```sql
SELECT * FROM email_outbox WHERE status = 'PENDING' AND next_attempt_at <= :now
ORDER BY next_attempt_at LIMIT 20
FOR UPDATE SKIP LOCKED
```
- `FOR UPDATE`: yeh rows meri hain jab tak commit na ho.
- `SKIP LOCKED`: doosra worker (doosra server) locked rows ka wait nahi karta, **agli free rows le leta hai.**
Test: 30 emails, 2 workers parallel → har email exactly ek baar (`doesNotHaveDuplicates`). Yeh ek simple job queue hai,
PostgreSQL ke andar.

---

## 4. Retries, backoff, dead letter

```java
void markFailed(String error, Instant at) {
    attempts++;
    if (attempts >= MAX_ATTEMPTS) status = EmailStatus.FAILED;                     // dead letter
    else nextAttemptAt = at.plus(Duration.ofMinutes(1L << (attempts - 1)));        // 1, 2, 4, 8 min
}
```
- Exponential backoff: SMTP 1 minute ke liye down hai toh har second hammer mat karo.
- 5 baar fail → FAILED. Admin `GET /email-outbox?status=FAILED` pe dekh sakta hai. Yeh "dead-letter queue" ka simple roop hai.
- At-least-once: crash bilkul galat moment pe hua toh ek email do baar ja sakta hai. Notifications ke liye theek hai;
  payments ke liye nahi hota.

---

## 5. Safe by default

- `OPSPILOT_MAIL_MODE=log` default: email sirf log hota hai (`r***@coolair.in`, subject), body kabhi nahi. Row pe
  `sent_via = LOG` likha jaata hai, taaki koi galti se na samjhe ki email gaya.
- Invitation link email mein nahi bheja: token DB mein sirf hash hai (D-022). Raw link outbox mein daalna = plain-text secret
  database mein. Security vs convenience ka real trade-off.
- Notification `link` sirf relative path (`CHECK (link LIKE '/%')`): koi `https://evil.example` link nahi bana sakta.

---

## Practice tasks

1. **Easy:** Test likho: disabled technician ko assign... (ruko, woh allowed hi nahi). Toh: customer login disable karo,
   phir invoice issue karo → us login ko notification nahi milni chahiye.
2. **Medium:** Per-user preference: "mujhe JOB_SCHEDULED ke emails mat bhejo". Table design karo; `NotificationService`
   mein kahan check hoga?
3. **Think:** Invitation emails securely kaise bhejoge? Do options socho aur trade-offs likho.

## Interview questions

- What is the transactional outbox pattern? What problem does it solve?
- `@EventListener` vs `@TransactionalEventListener(AFTER_COMMIT)`: what changes?
- How do you run a background job on multiple servers without processing the same row twice?
- At-least-once vs exactly-once delivery: what did you choose and why?
- Why didn't you use Kafka?
