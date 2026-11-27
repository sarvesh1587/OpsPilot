# Milestone 35 walkthrough: homepage, password reset, sign-up, rate limit

## 1. Forgot password: link ka token kahan rehta hai?
User "Forgot password?" dabata hai -> org code + email -> server hamesha `202` deta hai, account ho ya na ho.
Kyun? Agar "ye email nahi mila" bolte, toh koi bhi script se pata kar sakta tha ki kaun customer hai (account enumeration).

Email mein link: `/reset-password#token=...`. Teen rules:
- Token random 256-bit, database mein sirf uska **SHA-256 hash**. DB leak ho jaye toh bhi link kaam nahi karega.
- Token `#` ke baad (fragment): browser fragment kabhi server ko nahi bhejta, toh access logs mein nahi aata.
- Outbox mein email body sirf `{{SETUP_LINK}}` placeholder ke saath save hoti hai; token email bhejte waqt banta hai (D-057 wala pattern).

Link ek baar, ek ghante ke liye. Naya link maanga toh purane revoke. Password badla toh **saare sessions** (refresh tokens) revoke:
agar kisi ne password chura ke login kiya tha, woh bhi bahar.

## 2. Spam se bachao: 2 minute ka gap
Koi "Send" 50 baar dabaye toh 50 emails nahi jaane chahiye. Listener check karta hai: is person ko pichhle 2 minute mein
reset email gaya? Haan toh skip. Response phir bhi wahi `202`, toh attacker ko kuch pata nahi chalta.

## 3. Change password (logged in)
Current password zaroori (koi khula laptop use kare toh password na badal sake). Galat password baar baar = login jaisa
throttle. Badalne ke baad: baaki devices sign out, is device ko naya session (naya refresh cookie) mil jaata hai.

## 4. Company self-sign-up
`/signup` pe company apna naam aur **organization code** chunti hai. Code available hai ya nahi, typing rukne ke 400 ms
baad server se poochte hain (debounce), aur purana slow answer naye ko overwrite nahi karta.
Sabse important: pehle ADMIN ka setup link **sirf email pe** jaata hai, response mein kabhi nahi. Isse prove hota hai ki
email us insaan ka hi hai. Platform admin wala `TenantService.create` hi reuse kiya: organization banane ka ek hi tarika.
`admin`, `api`, `platform` jaise codes reserved hain.

## 5. Per-IP rate limit
Ek filter har IP ke requests ek minute ki window mein ginta hai: login jaise endpoints 20/min, baaki API 600/min. Zyada
hue toh `429` + `Retry-After`. Memory mein hai, toh 3 servers pe limit 3x ho jaati hai: abuse rokne ke liye kaafi, exact
limit ke liye Redis chahiye jo abhi nahi laana (D-045). AWS load balancer ke peeche asli IP `X-Forwarded-For` se aata
hai, par sirf prod profile mein trust karte hain, warna koi bhi header bhej ke limit se bach jaata.

## 6. Test ne kya pakda (interview story)
Pura backend suite chalaya toh 7 tests fail: ek web-slice test (sirf controllers load hote hain) mein `Clock` bean nahi
tha, aur naya filter usse maang raha tha. Fix: `ObjectProvider<Clock>` se, na mile toh system clock. Seekh: naya filter
har test context mein load hota hai, toh uski dependencies kam rakho.

## 7. Homepage
Pehla version simple tha, pasand nahi aaya. Naya: dark launch-page look, glow + grain, tilted product shot, bento grid,
scroll pe reveal. Animation rules: sirf `transform`/`opacity`/`filter`, ease-out curve, reduced-motion pe sab turant
dikhe. Fake numbers nahi: pricing "pilot mein free" hai kyunki asli price abhi decide nahi hua.

## Practice task
Reset email ka gap 2 minute se 5 minute karo aur `pressingSendAgainDoesNotFloodTheInbox` test chalao. Phir socho:
gap per person hai ya per IP? Dono ka fayda/nuksaan kya hai?
