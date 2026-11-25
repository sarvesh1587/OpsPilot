# Milestone 6 walkthrough: assets (equipment at customers)

Field service ka center hai **equipment**: Hotel Taj ka lobby AC, Tower One ki lift. Ab har asset kisi customer ka hai:

```
Ravi (MANAGER) --POST /assets {customerId: taj, "Lobby AC 1", serial SN-100}--> asset
GM of Hotel Taj --GET /portal/assets--> sirf Hotel Taj ka equipment
```
Milestone 7 mein customer isi asset ke liye "AC kaam nahi kar raha" request raise karega.

---

## 1. Composite FK, finally in action

```sql
CONSTRAINT fk_assets_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id)
```
Milestone 1 mein yeh sirf ek example tha (DATABASE_DESIGN section 5). Ab real hai. Matlab:
`tenant_id = CoolAir` aur `customer_id = LiftCo ka customer` wali row **database insert hi nahi karega**.

Java mein bhi check hai:
```java
CustomerRef customer = customers.require(tenantId, request.customerId());   // 404 if not in MY organization
```
Toh do layers: service (friendly 404) + database (last safety net). Test
`databaseRejectsAssetPointingAtCustomerOfAnotherOrganization` raw SQL se seedha DB ko test karta hai.

**Body mein id = naya attack surface.** Pehle hum sirf URL ke ids check karte the. Ab body mein `customerId` hai. Attacker
apna asset LiftCo ke customer pe register karne ki koshish kar sakta hai. Test `cannotRegisterAssetForAnotherOrganizationsCustomer`
aur `cannotMoveAssetToAnotherOrganizationsCustomer` dono raste band karte hain.

---

## 2. Partial unique index, case-insensitive

```sql
CREATE UNIQUE INDEX uq_assets_tenant_serial ON assets (tenant_id, lower(serial_number)) WHERE serial_number IS NOT NULL;
```
- `lower(serial_number)`: "SN-100" aur "sn-100" same maane jaayenge. Yeh **expression index** hai.
- `WHERE serial_number IS NOT NULL`: chhote units ka serial pata nahi hota; bahut saare NULL allowed.
- `tenant_id` ke saath: CoolAir mein unique, but LiftCo bhi wahi unit register kar sakta hai.

Service pehle `serialNumberTaken(...)` check karti hai (achha 409 message), aur index race condition ka backup hai:
do requests same second mein aayein toh ek ko index rok dega, aur `GlobalExceptionHandler` usse bhi 409 bana deta hai.

---

## 3. Modules: CustomerDirectory

```java
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class CustomerDirectory {
    public CustomerRef require(UUID tenantId, UUID customerId) { ... }
    public Map<UUID, CustomerRef> findAll(UUID tenantId, Collection<UUID> customerIds) { ... }
    public Optional<UUID> customerIdOfLogin(UUID tenantId, UUID userId) { ... }
}
```
- `asset` module `CustomerRepository` ko touch nahi karta. Sirf yeh public, read-only API.
- `findAll(...)`: list page pe 20 assets hain, toh 20 alag queries nahi (**N+1 problem**). Ek `where id in (...)` query
  se saare customer names. Interview mein "N+1" zaroor bolo.

---

## 4. Bug: NULL parameter type in PostgreSQL

```java
// before
and (:category is null or lower(a.category) = lower(:category))
```
Category filter nahi bheja toh `:category = null`. PostgreSQL ko pata nahi null kis type ka hai, toh woh `bytea` maan leta
hai, aur `lower(bytea)` exist nahi karta → 500 error. Fix: Java mein pehle lower-case karo, SQL mein sirf `= :category`.

**Lesson:** `(:param is null or ...)` pattern achha hai, par null parameter pe function mat lagao.

---

## 5. Dates: LocalDate, not Instant

`installedOn`, `warrantyExpiresOn` → `DATE` column + Java `LocalDate`. Yeh ek **calendar day** hai, time zone nahi chahiye.
`createdAt` → `Instant` (exact moment, UTC). Interview: "Instant for events, LocalDate for calendar facts".

---

## Practice tasks

1. **Easy:** `GET /api/v1/assets?status=RETIRED` ka test likho.
2. **Medium:** "Warranty expiring in next 30 days" filter add karo (`warrantyExpiringBefore=2026-12-31`). Query aur index
   socho. Tenant ka time zone kyun matter karega jab "aaj" decide karna ho?
3. **Think:** Ek hotel ke 3 buildings hain. Kya `location` text kaafi hai, ya `customer_sites` table banani chahiye?
   Composite FKs kaise lagaoge?

## Interview questions

- How does the database stop an asset from pointing at another tenant's customer?
- What's a partial index and an expression index? Why both here?
- What is the N+1 problem and how did you avoid it on the asset list?
- Why `LocalDate` for warranty and `Instant` for createdAt?
