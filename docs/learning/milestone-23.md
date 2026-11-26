# Milestone 23 walkthrough: inventory screens

## 1. Browser test ne backend bug pakda
Receive dabaya → stock badha, par screen par "Cannot reach the server". Do galtiyan thi:
1. **Backend:** response mein ledger row ka `id: null`. `StockLedger.apply` ne id banaya, insert kiya, aur phir phenk
   diya. Fix: `apply` ab `Applied(movementId, balanceAfter)` lautata hai. Test add kiya.
2. **Frontend:** Zod ne `id: null` reject kiya (schema mein string hai: sahi!), par error handler har non-HTTP error ko
   "network" bata raha tha. Ab: HTTP response nahi aaya → network; kuch aur → "Something went wrong on this screen".

Sabak: response ko schema se validate karna (Zod) ek contract test ki tarah kaam karta hai. Aur error messages jhooth
na bolein, warna debugging galat disha mein jaati hai.

## 2. Ledger: kabhi edit nahi, sirf naya row
Galti se 10 extra receive ho gaye? Row delete nahi karte: ek ADJUSTMENT −10 reason ke saath. Har badlav ka record,
`balanceAfter` se kisi bhi waqt ka stock pata chalta hai (accounting jaisa).

## 3. Notification se seedha filter
Low-stock notification ka link `/inventory/stock?itemId=...`. Page `useSearchParams` se filter padhta hai, toh link
share/bookmark bhi ho sakta hai.

## Practice tasks
1. Stock list ko CSV mein download karo (sirf current filter).
2. Transfer dialog mein "From" chunte hi us jagah ka current stock dikhao.

## Interview questions
- Append-only ledger vs current-balance table: dono kyun rakhe?
- Runtime schema validation (Zod) ke fayde aur kharche?
- Error message design: user ke liye vs developer ke liye?
