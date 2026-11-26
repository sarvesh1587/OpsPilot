# Milestone 22 walkthrough: equipment screens

## 1. Ek component, do jagah
`AssetsList` ko `customer` prop do toh woh customer page ka block ban jata hai (customer fixed, column chhupa), bina prop
ke poori list. Same query, same dialog: code ek, behaviour do.

## 2. Unique, case ignore karke
`dk-50-0001` aur `DK-50-0001` ek hi serial hai. Database mein unique index `lower(serial_number)` par (Milestone 6),
isliye UI ko check karne ki zaroorat nahi: `409` ka message seedha dikhate hain.

## 3. Retire, delete nahi
Purane jobs aur invoices us machine ko refer karte hain. Delete karoge toh history tootegi. Retire = naye requests/jobs
mein offer nahi hoga, history safe.

## Practice tasks
1. Asset detail par uske saare work orders dikhao (backend mein `assetId` filter chahiye: pehle API doc update karo).
2. Category ke liye free text ki jagah suggestions (`<datalist>`) jo existing categories se bane.

## Interview questions
- Soft delete vs hard delete vs status (retire)? Kab kya?
- Case-insensitive uniqueness PostgreSQL mein kaise? (`lower()` index, `citext`)
