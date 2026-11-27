# Milestone 34 walkthrough: suppliers aur purchase orders

## 1. Business flow
Store mein capacitor kam ho gaye -> **Reorder** tab dikhata hai -> manager supplier chun ke **purchase order (PO)** banata
hai -> supplier ko bhej diya (**Mark as ordered**) -> maal aaya (**Receive goods**, poora ya thoda) -> stock badh jaata hai.

Status: DRAFT (badal sakte ho) -> ORDERED (lines freeze, supplier se yahi tay hua) -> PARTIALLY_RECEIVED -> RECEIVED.
Cancel sirf tab tak jab tak kuch aaya nahi. Maal aa gaya toh woh asli stock hai, galti ho toh stock adjustment karo.

## 2. Sabse important design rule: stock sirf ledger se badhta hai
Milestone 10 mein rule banaya tha: `StockLedger` hi akela code hai jo stock badal sakta hai (har change = ek ledger row).
PO receive bhi isi se hota hai: ek normal RECEIPT movement, bas `purchase_order_id` bhara hota hai. Aur PO ka
"kitna aaya" usi transaction mein update hota hai. Dono ek saath hote hain ya dono nahi: kabhi mismatch nahi.

Isliye purchasing ko alag package nahi banaya: `StockLedger` package-private hai (bahar se koi use nahi kar sakta),
purchasing ko usi `inventory` package mein rakha.

## 3. Do log ek saath same delivery book karein toh?
Ravi aur Priya dono "5 aaye" daalte hain, PO pe 5 hi baaki the. Bina lock ke dono check pass karte (dono ne 5 baaki
padha) aur stock 10 ho jaata. Solution: receive karte waqt PO row lock (`SELECT ... FOR UPDATE`, JPA mein
`@Lock(PESSIMISTIC_WRITE)`). Doosra wait karta hai, phir "baaki 0" dekhta hai aur 422 milta hai. Test: do threads, ek 200
ek 422, stock 5.

## 4. Reorder suggestion ka formula
`suggested = 2 x reorder level - stock - jo pehle se order pe hai` (kam se kam 0, upar round). Simple aur samjhane layak.
Asli companies demand forecasting karti hain, woh baad ki baat hai.

## 5. Test ne asli bug pakda (interview story)
Tenant isolation test likha: "Lift Co ko Cool Air ki suggestions nahi dikhni chahiye". Pehli run mein FAIL: Lift Co ko
1 row dikhi! SQL mein PO wale hisse pe `tenant_id = ?` tha, par items pe nahi. Fix: `WHERE i.tenant_id = ?`.
Seekh: **plain SQL mein har table pe tenant filter khud lagana padta hai**, aur isolation tests isi liye har feature ke
saath likhte hain. Claim karne se pehle test chalao.
