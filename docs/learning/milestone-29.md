# Milestone 29 walkthrough: har role ke liye layout

## 1. Kaun kahan kaam karta hai
Office wale desk pe, bade screen pe, bahut saare pages. Technician site pe, ek haath mein phone. Customer kabhi kabhi
aata hai. Isliye: office = sidebar (sab ek nazar mein), technician/customer = neeche tab bar (anguthe ki pahunch).

## 2. Ek component, teen shapes
Teen alag layouts likhte toh header, bell, theme switch teen baar. Ek `AppLayout` mein role se decide hota hai.
`navFor(role)` sirf data deta hai (groups + items), isliye uska unit test aasaan hai.

## 3. `position: fixed` ki takkar
Technician ke job page pe "Accept job" bar bhi neeche fixed tha, aur ab tab bar bhi. Bar ko `bottom: 3.5rem + safe-area`
pe rakha. `env(safe-area-inset-bottom)` iPhone ke home indicator ke liye jagah chhodta hai.

## 4. Accessibility: same naam, ek hi dikhe
Sidebar aur tab bar dono `nav aria-label="Main"`. Jo CSS se `display:none` hai woh screen reader ko dikhta hi nahi,
isliye ek waqt pe ek hi "Main" navigation hota hai.

## Practice tasks
1. Office sidebar ko collapse hone wala banao (sirf icons), choice localStorage mein.
2. Tab bar pe unread notification ka chhota dot lagao.

## Interview questions
- Mobile-first design ka kya matlab hai? Breakpoints kaise choose karte ho?
- `position: fixed` vs `sticky` mein farak? Kab kaunsa?
