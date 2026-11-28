# Milestone 39 walkthrough: Hindi aur English, har user ki apni pasand

## 1. Language kahan save hoti hai?
Do jagah, alag kaam ke liye:
- **Account pe** (`users.language`, V20): Tara ne Hindi chuni, toh kal naye phone pe login karegi tab bhi Hindi
  milegi. Login response aur `/auth/me` dono `language` bhejte hain, frontend usi se screen set karta hai.
- **Device pe** (`localStorage`): login page pe abhi koi user nahi hai, toh choice sirf is phone pe yaad rehti hai.
  Pehli baar browser ki language dekh ke guess karte hain (`hi-IN` hai toh Hindi).

`PUT /api/v1/auth/me/language` sirf apne liye hai: user id body mein nahi aata, JWT se aata hai. Wahi rule jo
tenant ke liye hai: pehchaan hamesha trusted token se, request body se nahi. `en|hi` ke alawa kuch bhi -> 400
(`@Pattern` validation), bina login -> 401.

## 2. Library kyun nahi li? (react-i18next etc.)
Hamari zaroorat chhoti hai: do languages, koi plural rules ka jhanjhat nahi. Toh 60 line ka module:
```ts
t('My jobs')                          // en: "My jobs", hi: "मेरे जॉब"
t('{n} new jobs need your answer', { n: 3 })
```
**English text hi key hai** (isko "gettext style" bolte hain). Fayde:
1. Code padhne mein saaf: `t('Send request')` dekh ke pata chalta hai button pe kya likha hai.
2. Kisi sentence ki Hindi abhi nahi likhi? English dikhegi. Kuch tootega nahi, khali screen nahi aayegi.
Nuksaan: English text badla toh Hindi entry ki key bhi badalni padegi. Ek test check karta hai ki har Hindi
entry mein wahi `{variables}` hain jo English mein, warna "{n}" galti se gayab ho jaata.

## 3. Language badli toh screen kaise badlegi?
React ko pata hona chahiye ki re-render karna hai. Do tareeke use kiye:
- `useLang()` = `useSyncExternalStore`: ek chhota module-level store, jisko React subscribe karta hai. Shared
  components (TextField, Button, Alert, Dialog, StatusBadge, Pager, SelectField) isse khud translate karte hain.
  Isliye zyada screens mein kuch badalna hi nahi pada: `label="Status"` likha hai toh "स्थिति" dikhega.
- `<RouterProvider key={lang}>`: language badalte hi pages remount hote hain, toh har jagah ka plain `t()`
  nayi language padh leta hai. Language roz-roz nahi badalti, toh remount ka chhota cost theek hai. Data
  TanStack Query ke cache mein hai, wo nahi jaata.

Ek galti jo pakdi: module ke top-level pe `t()` (jaise zod schema ke messages ya tabs ki list) **ek hi baar**
chalta hai jab file load hoti hai. Isliye wahan English hi rakhi, aur dikhate waqt translate kiya
(`TextField` error ko `t(error)` karta hai).

## 4. Kya translate kiya, kya nahi (sach-sach)
Hua: menu, header, login/password pages, technician app, customer portal, status badges, photos/signature,
notifications page, toasts.
Abhi nahi: office aur platform ki screens (menu ke alawa), server ke error `detail` text, notification aur email
ke text (DB mein English mein save hote hain), aur customer ka apna data (naam, notes) jo kabhi translate nahi hota.
Office wale log zyada tar English mein comfortable hain; Hindi ki asli zaroorat field technician aur customer ko hai.
Isliye pehle wahi kiya.

## 5. Hindi kaisi likhi?
Bol-chaal wali: "जॉब", "इनवॉइस", "AMC" jaise shabd waise hi rahe jaise log bolte hain. "कार्य आदेश" jaisi
sarkari Hindi technician ko samajh nahi aayegi. `<html lang="hi">` bhi set hota hai, taaki screen reader Hindi
uchcharan use kare.

## 6. Test kaise kiya
- Backend (2): Tara Hindi chunti hai, Ravi pe asar nahi, agle login pe Hindi wapas; "fr" -> 400, bina login -> 401.
- Vitest (4): fallback aur variables; har Hindi entry ke variables; switch dabane pe PUT jaata hai aur heading
  "मेरे जॉब" ho jaati hai; portal page aur status badge Hindi mein, par customer ka data ("Lobby AC") waisa hi.
- Browser test: Tara phone pe Hindi chunti hai; ek bilkul naya browser (kuch saved nahi) mein login ke baad bhi
  Hindi aati hai, kyunki account se aayi.

## Interview mein kaise bolein
"Language per-user account setting hai, JWT se identify hoti hai. Frontend mein English-text-as-key wala chhota
i18n module banaya, missing translation pe English fallback. Shared UI components khud translate karte hain, isliye
change kam files mein hua, aur ek test har translation ke placeholders check karta hai."
