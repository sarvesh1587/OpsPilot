# Milestone 13 walkthrough: reporting

Manager ka sawaal: "Is mahine kitne jobs hue, kaun technician fast hai, kitna paisa aaya, kitna baaki hai?"

```
GET /reports/operations?from=2026-11-01&to=2026-11-30   → requests, jobs, average times
GET /reports/technicians?...                             → Tara: 2 jobs, avg 3.0 h on site
GET /reports/revenue?...                                 → INR invoiced 1770.00, collected 680.00, per month
GET /reports/receivables                                 → 500 overdue 1-30 days, 400 overdue 61-90 ...
GET /reports/inventory?...                               → stock value per warehouse, most used parts
```

---

## 1. One query, many numbers: `FILTER`

```sql
SELECT
  count(*) FILTER (WHERE created_at >= ? AND created_at < ?)                           AS received,
  count(*) FILTER (WHERE status = 'APPROVED' AND reviewed_at >= ? AND reviewed_at < ?) AS approved,
  round((avg(extract(epoch FROM reviewed_at - created_at))
         FILTER (WHERE reviewed_at >= ? AND reviewed_at < ?) / 3600)::numeric, 1)    AS avg_review
FROM service_requests WHERE tenant_id = ?
```
Teen alag queries ki jagah ek table scan. `FILTER (WHERE ...)` = "sirf in rows pe yeh aggregate". Purana tareeka
`sum(CASE WHEN ... THEN 1 ELSE 0 END)` bhi chalega, FILTER zyada readable hai.

`extract(epoch FROM interval)` = seconds. `/3600` = hours. `avg` khaali set pe `NULL` deta hai → API mein `null`, 0 nahi
(0 hours jhooth hota).

---

## 2. "Aaj" kiska aaj? Time zones again

Server UTC mein hai. Pune mein 26 Nov 01:30 = UTC mein 25 Nov 20:00. Report "26 Nov" ke liye ho toh:
```java
Instant start = from.atStartOfDay(zone).toInstant();          // 2026-11-26T00:00+05:30 = 25 Nov 18:30Z
Instant end   = to.plusDays(1).atStartOfDay(zone).toInstant(); // exclusive
```
SQL: `completed_at >= start AND completed_at < end`. Test exactly yahi check karta hai (20:00Z wala job 26 Nov mein).

Kyun `[start, end)` aur `BETWEEN` nahi? `BETWEEN` dono ends include karta hai: 23:59:59.999 wali problems. Half-open range
mein koi gap ya overlap nahi. Aur index use hota hai (column pe function nahi lagaya).

---

## 3. Money reports: definitions first

Sabse badi galti reporting mein: ek hi shabd, do matlab. Isliye D-043 mein likha:
- **invoiced** = issue_date period mein, VOID nahi.
- **collected** = payment ki received_on period mein (October ka invoice, November ka payment → November collected).
- Currencies kabhi add nahi hoti (INR + USD = bakwaas number).

Aging:
```sql
coalesce(sum(total - amount_paid) FILTER (WHERE ? - due_date BETWEEN 1 AND 30), 0) AS d30
```
`date - date` PostgreSQL mein integer days deta hai.

---

## 4. Why plain SQL here (and not JPA)?

JPA entities ek-ek row ke liye hain (load, change, save). Reports hazaron rows ko **group** karte hain; entities load karke
Java mein count karna slow aur memory-heavy hai. Database grouping mein expert hai, usse karne do.
Module rule (D-018) writes ke liye tha. Reporting sirf padhta hai, aur har query `tenant_id = ?` se shuru hoti hai.
Interview line: **"Write side through aggregates and module APIs; read side for reports can be plain SQL."** (CQRS ka
chhota roop.)

---

## 5. Testing reports honestly

Problem: API `created_at = now()` likhta hai, toh "average 3 hours" kaise test karein? Rows API se banao (real flow), phir
SQL se sirf time set karo:
```java
jdbc.update("UPDATE work_orders SET started_at = completed_at - interval '2 hours' ... WHERE id = ?::uuid", one);
```
Aging dates "today se relative" (today - 40 days), taaki test kal bhi pass ho, 2027 mein bhi.

---

## Practice tasks

1. **Easy:** Operations report mein "average hours from approval to job completion" add karo.
2. **Medium:** `GET /reports/revenue.csv` (CSV export). Content-Type kya hoga? Money ko kaise format karoge?
3. **Think:** Ek tenant ke 5 lakh work orders hain, report 4 second leta hai. Kya karoge? (Index? Materialized view? Cache?
   Read replica?) Har option ka trade-off.

## Interview questions

- How do you compute several counts in one SQL query?
- How do you build "per day" reports for users in different time zones?
- Why half-open time ranges?
- When would you use JPA, and when plain SQL?
- How do you test a report whose input depends on the current time?
