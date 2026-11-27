# Milestone 32 walkthrough: accessibility (a11y)

## 1. Automatic checks (axe-core)
Har e2e run mein axe 20+ screens check karta hai (light, dark, phone). Ek bhi WCAG A/AA violation = test fail.
Pehle run mein hi 4 asli problems mili:
- Search button ka screen-reader naam ("Search (Ctrl K)") visible text se match nahi karta tha. Voice control users
  jo dikhta hai wahi bolte hain ("click Search"), naam match hona chahiye.
- Grey background pe halka grey text: contrast 4.5:1 se kam.
- Sentence ke andar link sirf colour se alag tha. Colour-blind user ko dikhega hi nahi: underline zaroori.
- Sideways scroll hone wali table keyboard se scroll nahi hoti thi: `tabIndex={0}`.

## 2. Skip link
Keyboard user ko har page pe 15 menu links Tab karne padte. Pehla Tab "Skip to main content" dikhata hai.

## 3. Jo automatic test nahi pakad sakta (manual checklist)
- Screen reader (NVDA Windows / VoiceOver Mac): login karo, ek job banao, sab sunai deta hai?
- Browser zoom 200%: kuch kat toh nahi raha?
- Sirf keyboard: har button tak pahunch, focus ring dikhta hai, dialog Esc se band.
- Reduced motion setting on: animations band.

## Practice tasks
1. NVDA ya VoiceOver se technician ka "Accept job" flow karke dekho; jo atka uski list banao.
2. Chart mein keyboard support add karo aur a11y test chalao.

## Interview questions
- WCAG ke 4 principles (POUR) kya hain?
- `aria-label` kab use karna chahiye aur kab nahi? ("No ARIA is better than bad ARIA")
- Automatic a11y tools kitna pakadte hain, baaki kaise test karte ho?
