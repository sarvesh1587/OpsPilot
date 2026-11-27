# Milestone 30 walkthrough: search palette, Create menu, toasts

## 1. Command palette (Ctrl+K)
Linear, GitHub, VS Code sab mein hota hai: keyboard se kahin bhi jao. Humne naya backend endpoint nahi banaya:
paanch existing list APIs ko `?q=` ke saath parallel call kiya. Fayda: security wahi rehti hai (tenant token se,
role check server pe). Nuksaan: paanch requests; jab slow lage tab ek search endpoint banayenge.

## 2. `Promise.allSettled` vs `Promise.all`
`all`: ek fail toh sab fail. `allSettled`: har ek ka result alag, jo pass hue woh dikhao. Search mein ek list ka error
poori search ko khaali na kare.

## 3. ARIA combobox
Input pe `role="combobox"`, list pe `role="listbox"`, har row `role="option"`. Focus input mein hi rehta hai;
`aria-activedescendant` screen reader ko batata hai kaunsi row highlighted hai.

## 4. Dialog state URL mein (`?new=1`)
State component ke andar ho toh bahar se khol nahi sakte. URL mein ho toh header menu, palette, page button sab ek
hi dialog kholte hain. `replace: true` se Back button history mein faltu entries nahi aati.

## 5. Toast sirf success ke liye
Error toast 4 second mein gayab ho jaata hai aur user ko pata nahi kya theek karna hai. Isliye errors form ke andar,
success ka chhota confirmation toast mein. Global `MutationCache.onSuccess` + har hook ka `meta.success`.

## Practice tasks
1. Palette mein "recent" section: last 5 khole gaye items (localStorage, try/catch ke saath).
2. Technician ke liye bhi palette: sirf apne jobs search (`/technician/work-orders`).

## Interview questions
- Debounce vs throttle? Search box mein kaunsa aur kyun?
- `useSyncExternalStore` kab use karte ho? Context se kya farak hai?
- Toasts accessible kaise banate ho (aria-live polite vs assertive)?
