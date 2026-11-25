# Milestone 10 walkthrough: inventory

Parts aur stock, aur **kabhi bhi stock negative nahi hona chahiye, chahe 8 log ek saath le jaayein**:

```
Ravi --POST /inventory/receipts {MAIN, FLT-200, 10}--> MAIN: 10
Ravi --POST /inventory/transfers {MAIN -> VAN-TARA, 4}--> MAIN: 6, VAN-TARA: 4
Tara (job IN_PROGRESS) --POST /technician/work-orders/{WO-1}/parts {VAN-TARA, FLT-200, 3}--> VAN-TARA: 1
Tara --POST .../parts/returns {1}--> VAN-TARA: 2, job pe net 2 filters = 701.00
Ravi --GET /inventory/movements?itemId=FLT-200--> poori history: kisne, kab, kitna, kyun
```

---

## 1. Two tables: the number and the story

| Table | Kya hai | Analogy |
|-------|---------|---------|
| `stock_levels` | abhi kitna hai (ek number) | bank balance |
| `stock_movements` | har change ki line, kabhi delete nahi | bank statement |

Sirf number rakhte toh "5 filters kahan gaye?" ka jawab nahi hota. Sirf history rakhte toh har check pe `SUM()` chalana
padta. Dono rakhe, aur **dono ek hi class (`StockLedger`) ek hi transaction mein badalti hai**. Test check karta hai:
`SUM(quantity_change) == quantity`.

---

## 2. The lost update problem (yeh interview mein zaroor poochte hain)

Galat tareeka:
```java
StockLevel s = repo.find(...);           // Tara reads 2      Tom reads 2
s.setQuantity(s.getQuantity() - 2);      // Tara writes 0     Tom writes 0
repo.save(s);                            // 4 filters issued, only 2 existed!
```
Sahi tareeka, ek hi SQL statement:
```sql
UPDATE stock_levels SET quantity = quantity - ?
WHERE tenant_id = ? AND warehouse_id = ? AND item_id = ? AND quantity >= ?
RETURNING quantity
```
- PostgreSQL row lock leta hai. Tom ka UPDATE wait karta hai, phir **naye value (0) pe WHERE dobara check** karta hai, 0 rows
  update hoti hain → humara code `422 "Not enough stock: 0 available, 2 requested"`.
- Test: stock 5, 8 threads ek saath -1 → exactly **5 × 201, 3 × 422**, final 0.
- `CHECK (quantity >= 0)` = safety net, agar kabhi koi aur code galti kare.

Teen options yaad rakho: optimistic `@Version` (retry karna padega), `SELECT ... FOR UPDATE` (do round trips), conditional
`UPDATE` (ek statement). Counter jaisi cheez ke liye teesra best hai.

Addition ke liye upsert: `INSERT ... ON CONFLICT (warehouse_id, item_id) DO UPDATE SET quantity = stock_levels.quantity + EXCLUDED.quantity`.
Pehli baar row nahi hai toh insert, warna add. Yeh bhi atomic.

---

## 3. Append-only ledger with a trigger

```sql
CREATE FUNCTION stock_movements_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements is append-only: % is not allowed (record a correcting ADJUSTMENT instead)', TG_OP;
END; $$ LANGUAGE plpgsql;
CREATE TRIGGER trg_stock_movements_append_only BEFORE UPDATE OR DELETE ON stock_movements FOR EACH ROW ...
```
Java mein `@Immutable` (Hibernate kabhi UPDATE nahi bhejega), DB mein trigger (koi bhi nahi bhej payega, chahe psql se).
Galti hui? Accountant ki tarah **naya correcting entry** daalo (ADJUSTMENT + reason), purani line mat mitao.

CHECK constraints type aur sign ko jodte hain: ISSUE hamesha negative aur work order ke saath, TRANSFER hamesha transfer_id
ke saath, ADJUSTMENT bina note ke nahi. Galat data database mein ghus hi nahi sakta.

---

## 4. Deadlocks and lock order

Transfer A→B aur B→A ek saath:
```
T1: lock A ... wants B        T2: lock B ... wants A     → deadlock, PostgreSQL ek ko maar deta hai
```
Fix: hamesha **same order** mein lock lo (chhota warehouse id pehle):
```java
ordered.sort(Comparator.comparing(StockLedger.Entry::warehouseId));
```
Parts on job: pehle work order row lock (`findForUpdate`), phir stock row. Job complete sirf work order lock leta hai. Koi
cycle nahi = koi deadlock nahi. (Honest note: iske liye abhi alag concurrency test nahi hai; yeh design se hai.)

---

## 5. Module boundary again: WorkOrderDirectory

Inventory module ko jaanna hai "kya Tara is job pe hai, accepted hai, job chal raha hai?". Woh `WorkOrderRepository` nahi
chhoota. Workorder module ek public `WorkOrderDirectory.lockForPartsUse(...)` deta hai jo lock lekar rules check karta hai aur
sirf `WorkOrderRef(id, reference, customerId, status)` lautata hai. Lock caller ke transaction mein rehta hai (MANDATORY),
isliye do returns ek saath "used se zyada" check pass nahi kar sakte.

---

## 6. BigDecimal, always

```java
BigDecimal line = quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);   // 2 x 350.50 = 701.00
```
`0.1 + 0.2` double mein `0.30000000000000004` hai. Paise aur stock ke liye hamesha `BigDecimal` + DB mein `NUMERIC`.
Compare `compareTo` se karo, `equals` se nahi (`2.0` aur `2.00` `equals` mein alag hain!).

---

## Practice tasks

1. **Easy:** Test likho: transfer jahan `from == to` → 400.
2. **Medium:** Concurrency test: 10 threads A→B aur 10 threads B→A ek saath transfer karein. Sab complete hon (no deadlock
   error), aur total stock same rahe.
3. **Think:** "Reservation": job schedule hote hi parts reserve ho jaayein (abhi free stock kam dikhe). Kaunsa column/table
   add karoge? `quantity >= ?` wala WHERE kaise badlega?

## Interview questions

- What is a lost update? Show two ways to prevent it and which you chose for stock.
- Why keep both a balance and a ledger? How do you keep them consistent?
- How do you make a table append-only? Why both in Java and in the database?
- How do you avoid deadlocks when one operation updates two rows?
- Why BigDecimal? Why `compareTo` instead of `equals`?
