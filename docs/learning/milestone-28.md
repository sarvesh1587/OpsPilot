# Milestone 28 walkthrough: design system aur dark mode

## 1. Design token kya hota hai?
Ek naam jo *matlab* batata hai, rang nahi: `--surface` (card ka background), `--fg-2` (secondary text),
`--danger-soft` (error badge ka halka background). Component sirf naam use karta hai. Rang badalna ho toh ek jagah badlo.

## 2. Dark mode = variables swap
`:root { --surface: #fff }` aur `:root.dark { --surface: #101C1F }`. `<html>` pe `dark` class lagate hi poori app
badal jaati hai, ek bhi component touch kiye bina. Isi wajah se `text-slate-500` jaise "shade wale" naam hataaye:
dark mode mein woh naam jhooth bolta.

## 3. Tailwind v4 `@theme inline`
`--color-surface: var(--surface)` likhne se Tailwind `bg-surface`, `text-surface`, `border-surface` classes bana deta
hai. `inline` ka matlab: class seedha `var(--surface)` use kare, taaki runtime pe theme switch kaam kare.

## 4. Codemod
500 classes haath se badalna = galtiyan. Ek mapping table (`text-slate-500 -> text-fg-2`) aur regex script ne sab
files ek saath badli; jo map nahi hua woh script ne list kar diya, unhe haath se theek kiya.

## 5. Contrast (WCAG AA)
Normal text ke liye text aur background ka contrast ratio kam se kam 4.5:1. Script ne har pair check kiya; light mode
mein `--fg-3` 4.36 aaya, thoda gehra kiya. Colour-blind users ke liye status hamesha text ke saath (dot + "Completed").

## 6. Flash of wrong theme
React load hone se pehle page white dikh sakta hai. `index.html` mein chhota script pehle hi `dark` class laga deta hai.

## Practice tasks
1. Customer portal mein tenant ka brand colour: sirf `--primary` override karo (hint: `style={{'--primary': ...}}`).
2. Ek "high contrast" theme add karo teesri class ke saath.

## Interview questions
- CSS variables vs Sass variables: runtime pe kaun badal sakta hai aur kyun?
- Design tokens ke do layers (raw palette + semantic) kyun rakhte hain?
- WCAG AA mein text contrast ka rule kya hai? Large text ke liye kya alag hai?
