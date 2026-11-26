# Milestone 24 walkthrough: billing screens

## 1. Ek hi total, server ka
Agar screen bhi total calculate kare aur server bhi, toh rounding mein 1 paise ka farak aa sakta hai (JS float vs
BigDecimal HALF_UP per line). Customer ko invoice par ek number dikhega, screen par doosra: bharosa khatam. Isliye
editor sirf inputs bhejta hai; total save ke baad server se aata hai.

## 2. Draft vs issued
Draft: sab badal sakte ho. Issue: number milta hai (gapless, Milestone 11), customer ko notification, ab edit nahi.
Galti? Void (reason ke saath), naya invoice. Accounting mein "delete" nahi hota.

## 3. Form state: text, number nahi
`<input>` ka value string hai. "1." type karte waqt number banaoge toh "1" ho jayega aur user "1.5" likh hi nahi
payega. Isliye state mein text, regex se check, bhejte waqt `Number()`.

## Practice tasks
1. Draft editor mein line ko upar/neeche move karna (position).
2. Invoice list mein "Total outstanding" (server se: reports/receivables endpoint use karo, khud sum mat karo).

## Interview questions
- Gapless invoice numbering kaise karte ho concurrent requests mein?
- Money ke liye float kyun nahi? Rounding per line vs per invoice?
- Optimistic locking `version` ka draft editing mein kya role hai?
