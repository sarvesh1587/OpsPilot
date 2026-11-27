# Milestone 33 walkthrough: code splitting (lazy pages)

## 1. Problem kya tha
`vite build` poori app ko ek hi JavaScript file mein daal raha tha: 746 KB (gzip 217 KB). Technician ke phone pe
bhi billing, reports, inventory ka code download hota tha, jo woh kabhi kholega hi nahi. Slow 4G pe ye seconds ka
fark hai.

## 2. Solution: `React.lazy` + dynamic `import()`
```ts
const InvoicesPage = lazyPage(() => import('@/features/billing/components/InvoicesPage'), 'InvoicesPage')
```
`import()` ek function hai jo Promise deta hai. Vite (Rolldown) har `import()` ko alag file (chunk) bana deta hai.
`React.lazy` us Promise ko component bana deta hai: pehli baar page khulta hai tab file download hoti hai.

`React.lazy` ko `default` export chahiye, hamare pages named export hain (`export function InvoicesPage`). Isliye
`src/app/lazyPage.ts` ek chhota helper hai jo named export ko `default` bana deta hai.

## 3. `<Suspense>`: chunk aane tak kya dikhe
`AppLayout` mein `<Outlet>` ke around `<Suspense fallback={<LoadingPage />}>`. Sidebar aur header wahi rehte hain,
sirf page wali jagah skeleton dikhta hai. Suspense ko layout ke ANDAR rakhna zaroori hai; bahar rakhte toh har page
change pe poora screen blink hota.

## 4. Kya lazy NAHI kiya aur kyun
Login page, layout, route guards: ye har user ko sabse pehle chahiye. Inhe alag karte toh pehle main file, phir
login file: do round trip, fayda zero.

## 5. Result (measure kiya, guess nahi)
| | Pehle | Baad |
|---|---|---|
| Pehli JS file | 746 KB (217 KB gzip) | 325 KB (103 KB gzip) |
| Har page | usi mein | 2-17 KB alag |

Check kaise karein: `npm run build` ka output padho, ya browser DevTools > Network > JS, page badlo aur naye chunk
aate dekho.

## 6. Production build pe test
Dev server (`npm run dev`) chunks waise nahi banata jaise production. Isliye `npm run e2e:prod` same 12 tests
`vite preview` (asli build) pe chalata hai. Agar koi chunk ka path toota ho toh yahin pakda jaayega.

## Interview question
"Bundle size kaise kam kiya?" Route-level code splitting, pehla chunk 53% chhota (gzip), aur proof ke liye build
numbers + production build pe e2e tests.
