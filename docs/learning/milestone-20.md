# Milestone 20 walkthrough: technician app (phone-first)

Technician site par hai, ek haath mein phone, doosre mein tool. Isliye screen ka design alag sochna padta hai.

## 1. Ek state, ek button
Job ki state server batata hai: `status` (OPEN / IN_PROGRESS / COMPLETED) + `myAssignment` (PENDING / ACCEPTED).

| status + myAssignment | Button |
|---|---|
| OPEN + PENDING | Accept / Decline |
| OPEN + ACCEPTED | "I'm on site: start work" |
| IN_PROGRESS + ACCEPTED | Add part, Mark job complete |
| COMPLETED | kuch nahi, notes dikhao |

Button neeche fixed bar mein (angootha wahin pahunchta hai). Agar screen purani ho (kisi aur ne already start kar diya),
server row lock ke saath check karta hai aur `422` deta hai: UI sirf message dikhata hai.

## 2. Notification links = routes
Backend Milestone 12 se links bhejta hai: `/technician/jobs/{id}`. Frontend ne wahi route banaya (`/app` prefix ke saath).
Contract pehle likha tha, isliye ab kuch badalna nahi pada.

## 3. Parts: UI help karta hai, server decide karta hai
Pehle store/van chuno → sirf wahi items jinka stock > 0 hai, quantity ke saath. Phir bhi 9 maange aur 4 hain toh server
bolta hai "Not enough stock: 4 available, 9 requested". Kyun dono? Do technician ek saath last filter le sakte hain;
UI ka data purana ho sakta hai, database ka atomic UPDATE nahi (Milestone 10).

## 4. Notification text mein time
Pehle: "scheduled from 2026-11-27T04:30:00Z (UTC)". Technician ko 04:30 dikhega, asli visit 10:00 hai! Ab backend
organization ke zone mein likhta hai: "27 Nov 2026, 10:00-12:00 (Asia/Kolkata)". Purani notifications waise hi rahengi
(stored text hai), jo theek hai: history nahi badalte.

---

## Practice tasks
1. Complete dialog mein "Parts used" summary dikhao taaki technician bhejne se pehle check kar sake.
2. My jobs list ko har 60 second refresh karo jab tab visible ho (`refetchInterval` + `refetchIntervalInBackground: false`).
3. Offline socho: network chala gaya aur "Complete" dabaya. Kya karna chahiye? (Hint: retry, idempotency, queue.)

## Interview questions
- Mobile-first design ka matlab kya hai? Tailwind mein `lg:` prefix kaise kaam karta hai?
- Client-side validation hone ke baad bhi server-side check kyun zaroori hai? Race condition ka example do.
- `tel:` aur map links: native app ki jagah web app kab kaafi hai?
- Notification text ko kab render karna chahiye: likhte waqt ya padhte waqt? Trade-offs?
