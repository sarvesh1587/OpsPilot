# Milestone 21 walkthrough: customer portal

## 1. "Mera data" ka matlab: token, URL nahi
Portal ke kisi call mein customer id nahi jaata. `/portal/invoices` ko backend token se pata karta hai ki caller kis
customer ka login hai (Milestone 5). Agar frontend id bhejta, toh koi bhi DevTools mein id badal ke doosre ka invoice
maang sakta tha (IDOR). Test: new request ka body check karta hai ki `customerId` hai hi nahi.

## 2. Customer ki bhasha
Internal words customer ke liye nahi: WORK ORDER → "Visit", REJECTED → "Not accepted", balanceDue → "Still to pay".
Status ke saath ek line: "We have your request and will review it soon." Support calls kam hote hain.

## 3. Paisa: format karo, calculate mat karo
`0.1 + 0.2 = 0.30000000000000004` (JavaScript). Isliye frontend sirf server ka total dikhata hai (BigDecimal, D-038).
`Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' })` → ₹1,597.18.

## 4. Table vs cards
Phone par 5-column table scroll hota hai aur Total chhup jata hai (pehli screenshot mein yahi hua). Fix: phone par har
line ek card, `sm:` se upar table, totals dono ke bahar.

## Practice tasks
1. Invoice page par "Download PDF" (browser print CSS se: `@media print`).
2. Portal home par "next visit" card: `/portal/work-orders?status=OPEN` se sabse paas wala scheduled visit.
3. Request detail par agar work order ban gaya ho toh seedha uska link (backend se `workOrderId` chahiye: API kaise badloge
   bina purane clients tode?).

## Interview questions
- IDOR kya hai? Multi-tenant + multi-customer app mein kaise rokte ho?
- Floating point money mein kyun nahi? Alternatives (integer paise, BigDecimal, decimal.js)?
- Responsive design: table data ko mobile par kaise dikhaoge?
