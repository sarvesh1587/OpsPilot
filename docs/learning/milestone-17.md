# Milestone 17 walkthrough: frontend login and app shell

Backend ab tak sirf curl/tests se use hota tha. Ab browser mein: login, invitation se password set karna, role ke
hisaab se menu, notifications ka bell. Sab real backend ke against browser mein check kiya.

```
page load ──POST /auth/refresh (cookie)──> 200: token memory mein, user dashboard pe
                                            401: login page
API call ──401──> ek hi refresh ──> request dobara (sirf ek baar)
                       └─ refresh bhi 401 → session khatam, cache saaf, login page
```

---

## 1. Token kahan rakhein?

| Jagah | XSS script padh sakti hai? | Reload ke baad? |
|-------|---------------------------|-----------------|
| localStorage | haan | bacha rehta |
| JS variable (humara) | mushkil | gayab, refresh cookie se naya |
| HttpOnly cookie (refresh token) | nahi | bacha rehta |

Isliye: access token (15 min) memory mein, refresh token (7 din) HttpOnly cookie mein. Browser test: reload ke baad
storage khaali `{}{}`, phir bhi user logged in.

## 2. Single-flight refresh

```ts
let refreshInFlight: Promise<AuthResponse> | null = null
export function refreshSession() {
  refreshInFlight ??= axios.post('/v1/auth/refresh').then(...).finally(() => { refreshInFlight = null })
  return refreshInFlight
}
```
Refresh token har use pe **rotate** hota hai aur purana dobara use ho toh poori family revoke (Milestone 2). Teen
requests ek saath 401 laayein aur teeno refresh karein → doosri aur teesri purana token bhejengi → user logout. `??=`
ka matlab: "agar pehle se chal raha hai toh wahi promise do". **StrictMode** dev mein effects do baar chalata hai;
bina single-flight ke yahi bug aata. Test ne prove kiya: `??=` ko `=` karo toh test fail.

## 3. Route guards sirf UX hain

`RequireRole` technician ko `/platform` nahi dikhata, lekin asli suraksha backend hai: browser ka code koi bhi badal
sakta hai. Guard ka kaam: galat jagah pe user ko sahi jagah bhejna.

## 4. Error messages

Server ka `detail` text seedha mat dikhao; `status`/`code` pe switch karo. Login ke har 401 pe ek hi line
("Organization, email or password is not correct.") taaki koi pata na laga sake ki email exist karta hai. 429 pe
`Retry-After: 900` → "Try again in 15 minutes".

## 5. Invitation link ka `#token=`

`#` ke baad wala hissa (fragment) browser kabhi server ko nahi bhejta: na access logs mein, na `Referer` mein. Password
set hone ke baad `history.replaceState` se token address bar se bhi hata dete hain.

## 6. Tests

- Vitest + React Testing Library: user ki tarah test (`getByLabelText('Email')`, button click), implementation nahi.
- Fake axios adapter = fake server, real interceptors chalte hain.
- Browser check (Playwright, local backend + Postgres): invitation accept, reused link rejected, wrong password, login,
  reload, logout, platform admin, phone layout bina horizontal scroll, low-stock notification bell → click → read.

---

## Practice tasks
1. Ek `useHasRole(...roles)` hook banao aur Dashboard pe sirf ADMIN ko ek "Invite employee" button dikhao.
2. Notifications page pe "Unread only" ko URL mein rakho (`?unread=1`) taaki refresh pe bhi yaad rahe.
3. Test likho: refresh fail hone par query cache clear hota hai.
4. 15 minute baad access token expire hone ka browser mein test kaise karoge bina 15 minute ruke? (hint: backend config)

## Interview questions
- JWT localStorage mein kyun nahi? HttpOnly cookie CSRF ka risk kaise laati hai aur SameSite kya karta hai?
- Refresh token rotation aur reuse detection kya hai?
- Axios interceptor mein 401 pe retry loop kaise rokoge?
- React StrictMode effects do baar kyun chalata hai?
- Frontend route guard ko security kyun nahi maana jaata?
