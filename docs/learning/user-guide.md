# OpsPilot user guide: roles aur kaise kya karein

Ye guide code se check karke likhi hai (backend `@PreAuthorize` rules + frontend screens), demo ke hisaab se.
Demo login: org code `demo`, emails `priya/ravi/tara/meera@demo.example`, password `.env` ka `OPSPILOT_DEMO_PASSWORD`.

## 1. Kya ye sirf ek organization ke liye hai?

Nahi. OpsPilot **multi-tenant SaaS** hai: ek hi app aur ek hi database mein bahut saari companies (organizations)
apna alag kaam chalati hain. Har company ka apna **org code** hota hai (jaise `demo`, `acme`).

- Login pe teen cheezein: **org code + email + password**. Same email do alag orgs mein alag account ho sakta hai.
- Har table mein `tenant_id` hai, aur tenant hamesha login token se aata hai, request body se kabhi nahi. Ek org ka
  user doosri org ka data na dekh sakta hai na badal sakta hai (iske liye automated tests hain).
- **Nayi company khud signup nahi karti.** Platform admin (aap, SaaS owner) usse banata hai (neeche section 3).
- Org ko **Suspend** kiya toh us org mein koi bhi login ya token refresh nahi kar sakta. Wapas **Active** karo toh
  sab theek.

## 2. Roles: kaun kya kar sakta hai

Har user ka ek hi role hota hai. Paanch roles:

| Role | Kaun hai | Kahan login | Screen |
|---|---|---|---|
| Platform admin (SUPER_ADMIN) | SaaS chalane wala (aap) | `/login?platform` (org code nahi) | Organizations page |
| Admin | Company ka owner / boss | `/login` + org code | Poora office app |
| Manager | Office / dispatcher | `/login` + org code | Office app (staff management chhod ke) |
| Technician | Field mein kaam karne wala | `/login` + org code | Phone app (jobs) |
| Customer | Company ka client | `/login` + org code | Customer portal |

**Admin = Manager + extra.** Jo manager kar sakta hai woh admin bhi kar sakta hai.

### Platform admin
- Nayi organization banana, pehle admin ko invite karna.
- Saari organizations ki list, kisi org ko suspend / activate karna.
- Kisi org ke andar ka business data (customers, jobs, invoices) **nahi** dekh sakta. Woh sirf platform chalata hai.

### Admin (sirf admin ke kaam)
- **Employees**: naye admin / manager / technician invite karna, naam-phone-role badalna, disable / enable karna,
  setup link dobara bhejna.
- **Email outbox**: kaunsi emails gayi / atki, dekhna.
- Rule: org mein kam se kam **ek active admin** hamesha rahega. Aakhri admin ko disable ya demote nahi kar sakte,
  aur koi apne aap ko disable nahi kar sakta.
- Baaki sab jo manager kar sakta hai.

### Manager (aur admin)
- **Customers**: banana, edit, deactivate / activate, aur customer ke portal logins invite / disable karna.
- **Equipment (assets)**: customer ki machines (AC, chiller...) add / edit / retire.
- **Service requests**: phone pe aayi request log karna, customer ki request approve (job ban jaati hai) ya reject.
- **Work orders (jobs)**: job banana, technician assign / hatana, cancel.
- **Schedule**: job ko time slot dena, kaunsa technician free hai dekhna. Ek technician ke do jobs overlap nahi
  ho sakte (database khud rokta hai).
- **Inventory**: items, warehouses, stock receive / adjust / transfer, movement history.
- **Invoices**: draft banana (ya job se seedha), issue karna, payment record karna (partial bhi), void karna.
- **Reports**: operations, technician performance, revenue, receivables (kiska kitna baaki), inventory.
- Employees ki list dekh sakta hai, par invite / edit nahi.
- Ctrl+K search, Create menu, notifications.

### Technician
- Sirf **apne assign hue jobs** dekhta hai (doosre technician ke nahi).
- Job **accept** ya **decline** (start hone se pehle), phir **start**, phir notes ke saath **complete**.
- Job chalte waqt **parts used / returned** record karna (stock apne aap kam / wapas hota hai).
- Apna schedule dekhna, stock / items dekhna (sirf padhna).
- Customers, invoices, reports, employees: kuch nahi.

### Customer
- Portal mein sirf **apni company** ka data: apni equipment, apni service requests, apne jobs ka status, apne
  invoices aur kitna baaki hai.
- Nayi **service request** daalna aur jo request abhi approve / reject nahi hui use cancel karna.
- Online payment abhi nahi hai: payment office record karta hai.
- Office ke pages kholne ki koshish kare toh access nahi milta (test se checked).

## 3. Nayi organization (company) kaise banti hai

1. `http://localhost:5173/login?platform` pe platform admin login (email / password `.env` ke
   `OPSPILOT_BOOTSTRAP_SUPER_ADMIN_*` se).
2. **Organizations > New organization**: org code (3-40 letters / digits / hyphen), naam, time zone, aur pehle
   admin ka naam + email.
3. Screen pe ek **one-time setup link** dikhta hai (sirf ek baar). Wahi link email mein bhi jaata hai.
4. Admin link kholta hai, apna password set karta hai, phir org code + email + password se login.

## 4. Naya technician (ya manager / admin) kaise add karein

1. **Admin** se login karo (manager nahi kar sakta).
2. **Employees > Invite**: naam, email, phone (optional), role = Technician.
3. Setup link screen pe dikhega + email jayega. Link **72 ghante** valid hai.
4. Technician link kholke password set kare, phir phone pe `/login` se org code + email + password.
5. Ab manager us technician ko jobs assign kar sakta hai.

Link expire ho gaya ya kho gaya? Employees list mein us user pe **resend invitation**: naya link banta hai aur
purana band ho jaata hai. (Sirf un logon ke liye jinhone abhi tak accept nahi kiya.)

Koi company chhod de: **Disable**. Turant login aur token refresh band; jo token pehle se hai woh max 15 minute mein
khatam. Wapas aaye toh **Enable**.

## 5. Naya customer kaise banayein (aur portal login)

Customer do cheezein hain: **customer record** (company / ghar, jiske liye kaam hota hai) aur optional **portal login**
(us customer ka koi insaan jo app mein dekh sake).

1. Admin ya manager: **Customers > New customer** (ya Ctrl+K > New customer): naam, contact, address.
2. Bas itne se jobs, equipment, invoices us customer ke liye ban sakte hain. Login zaroori nahi.
3. Portal chahiye toh customer page kholo > **Logins > Invite login**: us insaan ka naam + email.
4. Setup link (screen + email), 72 ghante. Woh password set karke org code + email se portal mein aata hai.
5. Ek customer ke kai logins ho sakte hain; har login alag disable / enable ho sakta hai.

## 6. Ek job shuru se aakhir tak (demo mein try karo)

1. Customer (meera) portal mein **service request** daalti hai.
2. Manager (ravi) request **approve** karta hai: job ban jaata hai. (Ya phone call ho toh manager khud request log
   kare, ya seedha **New job**.)
3. Manager technician (tara) **assign** karta hai aur **schedule** pe time deta hai.
4. Tara phone pe **accept > start > parts record > complete**.
5. Manager job se **invoice** banata hai, **issue** karta hai.
6. Meera portal mein invoice aur baaki amount dekhti hai. Payment aaye toh manager **record payment**.
7. Bell icon mein notifications aate hain: job assign / schedule hua, request approve / reject hui, job complete
   hua, invoice issue hua.

## 7. Emails ke baare mein

Abhi email mode **log** hai: koi asli email nahi jaati, email ka content backend ke log mein likha jaata hai, aur
setup link screen pe bhi dikhta hai. Asli email (SMTP) on karna ek alag step hai, aapki permission ke baad.

## 8. Jo abhi nahi hai (honest list)

- **Forgot password / password reset nahi hai.** Accept karne ke baad agar koi password bhool jaaye toh abhi koi
  screen nahi hai. Ye agla sensible feature hai (email se reset link, wahi invitation wala tareeka).
- Company khud signup nahi kar sakti (platform admin banata hai, upar section 3).
- Customer online payment nahi kar sakta.
- Password change (logged-in user) ki screen bhi nahi hai.
