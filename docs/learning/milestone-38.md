# Milestone 38 walkthrough: quotes aur AMC contracts

## 1. Quote ki life (state machine)
`DRAFT -> SENT -> APPROVED / DECLINED`, aur `DRAFT/SENT -> CANCELLED`. Har transition ek endpoint hai (`/send`,
`/approve`, `/decline`, `/cancel`) aur service pehle status check karti hai. Galat state mein 422 aata hai, ek
saaf message ke saath ("You have already answered this quote"). DB mein bhi CHECK constraints hain, jaise
"decided_at sirf APPROVED/DECLINED mein". Yaani code mein bug ho tab bhi galat data save nahi hoga.

Sent quote edit kyun nahi? Customer usko padh raha ho sakta hai. Approve ke time pe price badal jaaye, ye dhokha
hoga. Isliye badalna ho toh cancel karo aur naya quote banao.

## 2. Expired: store nahi, calculate
`valid_until` nikal gaya toh quote "expired" dikhta hai, par DB mein status SENT hi rehta hai. Har request pe
`validUntil < aaj (organization ki date)` check hota hai. Fayda: raat 12 baje koi job chalana nahi padta, aur time
zone ki galti nahi hoti (Pune ka "aaj" UTC ka "aaj" nahi hai).

## 3. Double tap se bachao
Customer ne "Approve" do baar daba diya, ya office ne usi second withdraw kar diya. Dono request
`SELECT ... FOR UPDATE` se row lock karti hain. Doosri request pehli ke khatam hone ka wait karti hai, phir status
dobara padhti hai (ab APPROVED), aur 422 paati hai. Interview mein isse "pessimistic locking" bolte hain. Office
edits mein `version` (optimistic locking) hai: purana version bheja toh 409.

## 4. AMC: date drift ka chhota sa trap
Har 1 mahine visit, pehla 31 Jan. Agar har baar "pichhli date + 1 month" karein: 31 Jan -> 28 Feb -> 28 Mar. Date
khisak gayi! Isliye hum hamesha pehle visit se ginte hain: visit n = `first + (n-1) x interval` -> 31 Jan, 28 Feb,
31 Mar. Test `visitsFarAwayWaitAndLaterVisitsKeepTheirDayOfMonth` ye check karta hai.

## 5. Background worker jo kabhi double job na banaye
`ContractWorker` har ghante `generateDue()` chalata hai. Teen suraksha:
1. Har contract apni alag transaction mein: ek fail hua toh baaki chalte rahein.
2. `FOR UPDATE SKIP LOCKED`: do server ek saath chalein toh jo row doosre ne pakdi hai use skip karo.
3. `UNIQUE (contract_id, due_date)`: upar sab fail ho jaaye tab bhi DB doosri job nahi banne dega.
Worker kisi user ke bina chalta hai, isliye tenant_id hamesha contract ki row se aata hai, request se nahi.
Tests mein worker band hai (`enabled: false`) aur test khud `generateDue()` bulata hai, taaki timing pe test na
toote.

## 6. Module boundaries
Quotes aur contracts ko job banana hai, par woh `work_orders` table mein seedha INSERT nahi karte. Woh
`WorkOrderService.createFor(...)` bulate hain, jo wahi checks karta hai jo office ke form pe hote hain (customer
active, equipment usi customer ki, technician active). Ek hi jagah rules, teen jagah se use.

## Practice task
"Quote se invoice": approved quote ki lines se invoice draft banao (`POST /api/v1/invoices/from-quote`). Test likho
ki doosri organization ka quote id dene pe 404 aata hai, aur do baar banane pe 409.
