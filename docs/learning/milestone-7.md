# Milestone 7 walkthrough: service requests

Ab business flow shuru hota hai:

```
GM (Hotel Taj) --POST /portal/service-requests {asset: Lobby AC 1, "AC leaking", HIGH}--> SR-000001 SUBMITTED
Ravi (MANAGER) --GET /service-requests?status=SUBMITTED--> queue
Ravi --POST /service-requests/{id}/approve--> APPROVED      (Milestone 8: work order banega)
     or /reject {reason}--> REJECTED, GM ko reason dikhega
```

---

## 1. State machine inside the entity

```java
public void approve(UUID reviewer, Instant at, ServiceRequestPriority newPriority) {
    requireSubmitted("approved");
    this.status = ServiceRequestStatus.APPROVED;
    ...
}
private void requireSubmitted(String action) {
    if (status != ServiceRequestStatus.SUBMITTED) {
        throw new BusinessRuleViolationException("Only SUBMITTED requests can be " + action + ...);
    }
}
```
- `setStatus()` hai hi nahi. Status sirf `approve / reject / cancel` se badalta hai. Rules **ek jagah**: koi bhi service
  galti se REJECTED ko APPROVED nahi kar sakti.
- Yeh "rich domain model" hai (vs "anemic model" jahan entity sirf getters/setters hoti hai aur rules services mein bikhre hote hain).

DB bhi backup deta hai:
```sql
CHECK ((status = 'REJECTED') = (rejection_reason IS NOT NULL))
```
"Rejected hai toh reason hona hi chahiye, aur reason hai toh rejected hi hona chahiye." `A = B` on booleans = "if and only if".

---

## 2. SR-000001: gap-free numbers under concurrency

UUID machines ke liye achha hai, insaan ke liye nahi ("aapka ticket 0193a4f2-... hai"?). Toh har organization ka apna counter:

```sql
INSERT INTO tenant_counters (tenant_id, name, last_value) VALUES (?, ?, 1)
ON CONFLICT (tenant_id, name) DO UPDATE SET last_value = tenant_counters.last_value + 1
RETURNING last_value
```
- Pehli baar: row nahi hai → insert 1. Baad mein: conflict → +1. **Ek hi statement**, toh beech mein koi aur nahi ghus sakta.
- Row **transaction ke end tak locked** rehti hai. Doosri request wait karti hai.
- Request fail hui (rollback) → counter bhi rollback → **no gaps**. Test `customerCanOnlyUseTheirOwnActiveAssets` mein 3 fail
  attempts ke baad bhi pehla real request SR-000001 hai.

**Why not `max(number) + 1`?** Do requests same time pe max = 5 padhengi, dono 6 banayengi. Race condition.
**Why not PostgreSQL SEQUENCE?** Sequence rollback pe number wapas nahi deta (gaps), aur har organization ke liye nayi
sequence banana padta.

Test: 8 threads ek saath request bhejte hain, aur result exactly SR-000001 se SR-000008 hai, koi duplicate nahi.
```java
for (Future<String> future : pool.invokeAll(tasks)) { references.add(future.get()); }
assertThat(references).containsExactlyInAnyOrder("SR-000001", ..., "SR-000008");
```

---

## 3. The asset must be YOUR asset

```java
AssetRef asset = assets.require(tenantId, assetId);          // same organization, else 404
if (!asset.customerId().equals(customerId)) {
    throw new ResourceNotFoundException("Asset", assetId);   // same org, different customer: also 404
}
```
Mrs Sharma Hotel Taj ke AC ka id guess karke request nahi daal sakti. Aur hum 404 dete hain, 403 nahi, taaki woh yeh bhi na
jaan sake ki id exist karti hai.

**Why not a 3-column FK `(tenant_id, customer_id, asset_id)`?** Asset doosre customer ko move ho sakta hai (D-029). Purane
requests ko purane customer ke saath rehna chahiye; 3-column FK move ko block kar deta. Toh yeh rule service mein hai, aur
2-column FK tenant ki guarantee deta hai.

---

## 4. Search by reference

```java
private static final Pattern REFERENCE = Pattern.compile("^(?:SR-)?0*(\\d{1,12})$", Pattern.CASE_INSENSITIVE);
```
"SR-000042", "sr-42" aur "42" teeno → 42. Manager phone pe jo bhi sune, type kar de.

---

## Practice tasks

1. **Easy:** Test likho: customer `CANCELLED` request ko dobara cancel kare → 422.
2. **Medium:** Customer apni SUBMITTED request ka description edit kar sake (`PUT /portal/service-requests/{id}`). APPROVED
   ke baad edit kyun nahi hona chahiye?
3. **Think:** 1000 requests/second wali company ke liye `tenant_counters` hot row bottleneck ban sakti hai. Kya alternatives
   hain? (Hint: gaps allow karo + sequence, ya number later assign karo.)

## Interview questions

- How do you generate human-readable, gap-free numbers safely with concurrent requests?
- What is a rich domain model? Where do your status rules live?
- Why check "asset belongs to customer" in code and not with a foreign key?
- How did you test concurrency? Why does a rollback not leave a gap?
