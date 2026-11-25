# Milestone 11 walkthrough: billing

Kaam ho gaya, ab **paisa**. Yahan ek paisa ki galti bhi bug hai:

```
Ravi --POST /invoices/from-work-order {WO-1, INR, partsTax 18, + labour 1.5h x 500}--> DRAFT, total 1712.18
Ravi --POST /invoices/{id}/issue {2026-11-25, due 2026-12-10}--> ISSUED, INV-000001
Ravi --POST /invoices/{id}/payments {500, UPI, UTR123}--> PARTIALLY_PAID, balance 1212.18
GM (Hotel Taj) --GET /portal/invoices--> INV-000001, balance 1212.18
```

---

## 1. BigDecimal and rounding rules

```java
static BigDecimal lineSubtotal(BigDecimal quantity, BigDecimal unitPrice) {
    return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
}
static BigDecimal lineTax(BigDecimal lineSubtotal, BigDecimal taxRate) {
    return lineSubtotal.multiply(taxRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
}
```
- 3 × 33.33 = 99.99, tax 18% = 17.9982 → **18.00**. 0.05 × 18% = 0.009 → **0.01**.
- Har line round, phir total = lines ka sum. Isse printed invoice pe lines hamesha total se match karti hain.
- `divide` bina scale ke `1/3` pe exception deta hai (`non-terminating decimal`). Hamesha scale + RoundingMode do.
- Rules ek hi class (`Money`) mein. "Rounding kahan hoti hai?" ka jawab: ek jagah.

**Client kabhi total nahi bhejta.** Agar bhejta, toh koi bhi `"total": 1` bhej deta.

---

## 2. Invoice numbers: why only on issue?

Draft banate hi number dete toh: 5 drafts bane, 2 delete hue → INV-3, INV-4 gayab. Auditor (aur GST rules) poochenge "gap kyun?".

```java
invoice.issue(counters.next(tenantId, "INVOICE"), issueDate, dueDate, me.userId(), clock.instant());
```
`counters.next` aur status change **ek transaction** mein. Issue fail hua (jaise no lines) → counter bhi rollback. Test:
B → INV-000001, empty fail, A → INV-000002, phir fixed empty → INV-000003. Koi gap nahi.

VOID invoice apna number rakhta hai (kabhi reuse nahi). Replacement ko next number milta hai.

---

## 3. Price snapshot

```java
lines.add(new InvoiceLine.Input(LineKind.PART, p.itemId(), p.sku() + " " + p.name(), p.quantity(), p.unitPrice(), partsTax));
```
Price **copy** hoti hai line pe. Kal filter 999 ka ho gaya, toh bhi purana invoice 350.50 hi dikhata hai (test hai).
Rule: **jo document customer ko gaya, woh baad mein nahi badalta.** Isliye invoice line pe `item_id` sirf reference hai,
price nahi padhte wahan se.

---

## 4. Partial payments and the race

```java
Invoice invoice = invoices.findForUpdate(id, tenantId)...   // SELECT ... FOR UPDATE
invoice.recordPayment(r.amount());                           // amount <= balance, else 422
```
Balance 1000, do cashier ek saath 600 record karte hain. Bina lock: dono 1000 dekhte, dono pass, 1200 paid!
Lock ke saath: doosra wait karta, phir 400 balance dekhta → `422`. Test: exactly `[201, 422]`, DB mein 600.

M10 mein stock ke liye conditional UPDATE use kiya tha, yahan row lock. Kyun? Yahan ek number nahi, poora aggregate
(status, amount_paid, payment row) ek saath badalta hai, aur rules Java (aggregate) mein hain. Lock = "ek baar mein ek".

---

## 5. Database as the last line of defence

```sql
CONSTRAINT ck_invoices_amounts CHECK (total = subtotal + tax_total AND amount_paid >= 0 AND amount_paid <= total),
CONSTRAINT ck_invoices_paid_status CHECK (
    (status = 'PAID' AND amount_paid = total)
 OR (status = 'PARTIALLY_PAID' AND amount_paid > 0 AND amount_paid < total)
 OR (status IN ('DRAFT', 'ISSUED', 'VOID') AND amount_paid = 0)),
```
Koi bhi bug (ya koi psql se) "PAID" likhe bina paise ke → database mana kar deta hai. Payments table pe append-only trigger.

---

## 6. The bug of this milestone

```
ERROR: could not determine data type of parameter $8
... and (? is null or (i1_0.status in (...) and i1_0.due_date < ?))
```
`(:overdueOn is null or ...)` mein `LocalDate` NULL tha. PostgreSQL ko `? is null` mein type samajh nahi aaya. M6 mein
`lower(:category)` wala bug isi family ka tha. Fix: boolean flag + date hamesha set:
```java
and (:overdueOnly = false or (... and i.dueDate < :today))
```
**Lesson:** "optional filter" queries mein NULL parameters PostgreSQL ke saath tricky hain. Har filter ka test likho.

---

## Practice tasks

1. **Easy:** Test likho: `PUT` draft with 201 lines → 400.
2. **Medium:** Payment reversal: `POST /invoices/{id}/payments/{paymentId}/reverse` jo ek negative row daale (edit nahi).
   Kaunse CHECK constraints badlenge? Status PAID → PARTIALLY_PAID kaise wapas jaayega?
3. **Think:** India GST: same state = CGST 9% + SGST 9%, doosra state = IGST 18%. Schema kaise badloge? Rounding kahan?

## Interview questions

- Why BigDecimal for money? What goes wrong with double? Why HALF_UP and why per line?
- How do you make invoice numbers gap-free? What happens to the number of a voided invoice?
- Two payments at the same time: how do you prevent overpayment? Why a row lock here and a conditional UPDATE for stock?
- Why copy prices onto invoice lines instead of joining to the catalog?
