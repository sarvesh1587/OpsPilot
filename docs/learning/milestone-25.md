# Milestone 25 walkthrough: reports

## 1. Number kahan banta hai?
Saare numbers SQL mein (Milestone 13, D-043 mein har ek ki definition). Frontend sirf dikhata hai. Isse dashboard aur
reports page kabhi alag number nahi dikhate.

## 2. "Is mahine" kiska mahina?
India mein 26 Nov 01:30 = UTC mein abhi 25 Nov. Browser ka `new Date()` UTC/local se month nikalega toh galat din aa
sakta hai. Hum `todayIn(orgTimeZone)` use karte hain; test isi edge case ko fake clock se check karta hai.

## 3. "0" vs "–"
Koi job complete hi nahi hui toh average time "0 min" likhna jhooth hai: "–" (no data). Aur 20 second ko "0 min" ki
jagah "under 1 min".

## Practice tasks
1. Revenue months ka simple bar chart (SVG, bina library) banao.
2. Reports ko CSV export karo.

## Interview questions
- OLTP database par reports chalane ke risks? Kab read replica / warehouse chahiye?
- Time zones ke saath "day" aur "month" boundaries kaise define karoge?
