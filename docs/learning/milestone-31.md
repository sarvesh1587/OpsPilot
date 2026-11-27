# Milestone 31 walkthrough: charts, skeletons, empty states

## 1. Chart library kyun nahi?
Do hi shapes chahiye the (months ke columns, horizontal bars). Library = ~100 KB extra har office page pe. 150 line ka
apna SVG/HTML component tokens use karta hai, dark mode free mein. Jab zoom/line charts chahiye, tab library.

## 2. Chart ke rules
- Y axis hamesha 0 se (warna chhota farak bada dikhta hai).
- Kabhi do y-axis nahi.
- Do series = legend; colour fixed order mein (invoiced hamesha teal).
- Colour-blind check: script se, aankh se nahi. Pehla teal "grey jaisa" nikla (chroma kam), thoda bright kiya.
- Exact numbers table mein ("Show as table"), screen reader ke liye `aria-label` mein saare values.

## 3. Missing month = zero
API sirf woh months deta hai jinmein kuch hua. 6 months ke chart mein khaali month skip karte toh Jun-Nov ki jagah
sirf Nov dikhta aur period chhota lagta. Isliye 0 dikhaya, aur yeh sach hai: us month koi invoice/payment nahi tha.

## 4. Skeleton loading
"Loading…" text ke baad page ek dum jump karta hai. Skeleton same shape ka grey placeholder hai, layout stable rehta hai.
`role="status"` + `aria-label="Loading"` screen reader ko ek baar batata hai.

## Practice tasks
1. ColumnChart mein keyboard se month select karna (Tab + arrow) aur tooltip dikhana.
2. Receivables bars mein late buckets ke liye texture/pattern (print aur colour-blind ke liye).

## Interview questions
- Bar chart y-axis zero se kyun shuru hona chahiye, line chart mein zaroori kyun nahi?
- Dual-axis charts misleading kyun hote hain?
- Skeleton vs spinner: kab kaunsa?
