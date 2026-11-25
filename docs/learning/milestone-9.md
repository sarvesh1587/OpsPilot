# Milestone 9 walkthrough: scheduling

Job kab hoga, aur **ek technician ek time pe do jagah nahi ho sakta**:

```
Ravi --PUT /work-orders/{WO-1}/schedule {10:00-12:00}--> Tara blocked 10:00-12:00
Ravi --PUT /work-orders/{WO-2}/schedule {11:00-13:00}--> 409 "tara is already booked on WO-000001 at that time"
Ravi --PUT /work-orders/{WO-2}/schedule {12:00-14:00}--> OK (back-to-back)
Ravi --GET /schedule/available-technicians?start=11:00&end=11:30--> [Tom]
```

---

## 1. The exclusion constraint (the star of this milestone)

```sql
CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE work_order_assignments ADD CONSTRAINT ex_wo_assignments_no_double_booking
    EXCLUDE USING gist (
        tenant_id WITH =,
        technician_id WITH =,
        tstzrange(busy_start, busy_end, '[)') WITH &&
    ) WHERE (busy_start IS NOT NULL);
```
Padho aise: **"koi do rows aisi nahi ho sakti jinka tenant same ho, technician same ho, AUR time range overlap kare (`&&`)".**
- `UNIQUE` constraint sirf "equal" check karta hai. `EXCLUDE` kisi bhi operator se check kar sakta hai, jaise overlap.
- `btree_gist`: GiST index normally ranges ke liye hai; yeh extension usme UUID ka `=` bhi allow karti hai.
- `'[)'`: start included, end excluded. 10-12 aur 12-14 overlap **nahi** karte.
- `WHERE (busy_start IS NOT NULL)`: sirf blocking rows check hoti hain.

**Race condition test:** do managers ek hi second mein Tara ko do alag jobs pe book karte hain. Dono ka Java pre-check
"free" bolta hai (doosre ka data abhi commit nahi hua). Phir database doosre ko rok deta hai:
```
ERROR: conflicting key value violates exclusion constraint "ex_wo_assignments_no_double_booking"
```
Yeh `DataIntegrityViolationException` → humara handler → `409`. Test result: exactly `[200, 409]`.

**Interview gold:** "Application checks give good messages; database constraints give guarantees. I use both."

---

## 2. Why copy the window onto assignments?

Rule technician ke liye hai, aur technician `work_order_assignments` table mein hai. Exclusion constraint **ek hi table**
dekh sakta hai. Toh job ka window har blocking assignment pe copy (`busy_start`, `busy_end`).

Copy ka risk: sync bigad jaaye. Isliye ek hi method sab decide karta hai:
```java
private void syncBlockedTime() {
    boolean blocking = isScheduled() && !status.isFinished();
    for (WorkOrderAssignment a : assignments) {
        if (blocking && a.getStatus().isOnJob()) a.blockTime(scheduledStart, scheduledEnd);
        else a.blockTime(null, null);
    }
}
```
Har change (assign, decline, remove, cancel, complete, schedule) ke baad yeh call hota hai. Aggregate ka fayda yahi hai.

---

## 3. A subtle Hibernate detail: flush mode

```java
@QueryHints(@QueryHint(name = "org.hibernate.flushMode", value = "COMMIT"))
List<WorkOrderAssignment> overlapping(...);
```
Hibernate query chalane se pehle pending changes DB mein bhej deta hai (AUTO flush). Humare pending changes mein naya busy
time hai, jo constraint tod deta, aur hume generic "conflicts with existing data" milta, achha message nahi. `COMMIT` flush
mode = "is query ke liye pehle flush mat karo". Doosre jobs ka data toh DB mein already hai.

---

## 4. Time zones

```java
public record ScheduleRequest(@NotNull OffsetDateTime start, @NotNull OffsetDateTime end, ...)
```
Request: `"2026-12-01T10:00:00+05:30"` (Pune ka 10 baje). Store: `Instant` → `TIMESTAMPTZ` → `04:30:00Z`. Response UTC mein.
Frontend organization ke `timeZone` (Asia/Kolkata) se wapas 10:00 dikhayega. **Server pe kabhi "local time" store mat karo.**

---

## 5. The bug the tests caught

Naya test: work order **bina asset** ke banaya → `500`!
```java
return Map.of();                                   // directories, when there are no ids
l.assets().get(w.getAssetId())                     // assetId == null
// Map.of().get(null) -> NullPointerException
```
Milestone 8 ke saare tests mein asset tha, toh bug chhupa raha. Wahi bug service request list mein bhi tha. Fix:
`Collections.emptyMap()` (jiska `get(null)` sirf `null` deta hai) + null guard + regression test.

**Lesson:** "optional" fields (asset, phone, ...) ke saath bhi tests likho. Happy path ke saath "missing" path bhi.

---

## Practice tasks

1. **Easy:** Test: completed job technician ka time free karta hai (complete ke baad same slot pe doosra job schedule ho jaaye).
2. **Medium:** Technician leave: `technician_unavailability (technician_id, start, end)`. Booking unke saath bhi overlap na kare.
   Ek hi exclusion constraint kaafi hoga? (Hint: dono ko ek "busy" table mein rakhna padega.)
3. **Think:** Working hours (9-6) aur travel time (30 min buffer) kaise add karoge?

## Interview questions

- How do you prevent double booking under concurrency? Why not only a SELECT check?
- What is an exclusion constraint? How is it different from UNIQUE?
- How do you store and return times across time zones?
- Tell me about a bug your tests caught.
