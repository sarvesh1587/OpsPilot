# Milestone 40 walkthrough: map, technician ki live location, din ka route

## 1. Teen alag cheezein
1. **Site pin**: customer ki site kahan hai (office set karta hai).
2. **Live location**: technician abhi kahan hai (technician khud share karta hai).
3. **Day route**: technician ke aaj ke stops, time ke order mein, directions ke saath.

## 2. Address se lat/lng kyun nahi nikala (geocoding)?
Free geocoder (jaise Nominatim) ko har customer ka address bhejna padta. Matlab customer ka data bahar ki service
ko jaata, aur Indian addresses ("Near Hanuman Mandir, Lane 3") pe ye aksar galat jagah batate hain. Isliye office
map pe tap karta hai, ya Google Maps se "18.52, 73.85" copy karke paste karta hai. Data bahar nahi gaya, aur pin
sahi jagah laga. Interview mein ye "privacy by design" ka achha example hai.

DB mein `NUMERIC(8,6)`: 6 decimal = lagbhag 10 cm. Float nahi, kyunki float mein 18.5196 kabhi 18.51959999 ban jaata hai.
CHECK constraint: dono hon ya dono null. Ek hi diya toh 400.

## 3. Live location: sirf latest, sirf jab share ho
- Table ki primary key `(tenant_id, user_id)`. Yaani ek technician ki **ek hi row**. Naya position aaya toh
  `INSERT ... ON CONFLICT DO UPDATE` (upsert). History store nahi hoti, koi "trail" nahi ki Tara din bhar kahan gayi.
- "Stop sharing" dabaya toh row **delete**. Default off.
- Time server likhta hai (`clock.instant()`), phone ka time trust nahi karte (phone ki ghadi galat ho sakti hai).
- 12 ghante se purana position map pe nahi dikhta: phone band ho gaya toh aisa na lage ki Tara wahan khadi hai.
- Phone har minute max ek baar bhejta hai (`watchPosition` + 60 s throttle). Battery aur server dono ke liye theek.
- Honest limit: web page band hai toh location nahi jaati. Background tracking ke liye native app chahiye, jo tumne mana kiya tha.

## 4. Map library: Leaflet + OpenStreetMap
Google Maps JS API ke liye key aur billing chahiye. Leaflet free hai, OpenStreetMap tiles free hain (demo ke liye;
heavy production use ke liye apna tile server ya paid provider, isliye `VITE_MAP_TILE_URL` config rakha).
Leaflet ~150 KB hai, isliye `React.lazy` se sirf map wali screens pe load hota hai. Baaki app ka size nahi badha.

Markers `divIcon` hain (plain HTML + CSS variables), toh light/dark mode dono mein theme ke colours aate hain, aur
Leaflet ki default marker images ka bundler wala jhanjhat nahi.

Map hamesha "extra" hai: wahi jobs aur technicians neeche list mein text mein bhi hain. Screen reader user, ya slow
phone pe tiles na load hon, tab bhi kaam chalta hai.

## 5. Directions: Google Maps ka link
Route optimisation (traveling salesman) nahi kiya: order wahi hai jo office ne schedule kiya. Har stop pe
"Directions" link: `https://www.google.com/maps/dir/?api=1&destination=lat,lng`. Phone pe ye seedha Maps app
kholta hai. Pin nahi hai toh address text se. Poore route ke liye aakhri stop destination, baaki `waypoints`.

## 6. Tenant isolation
Har query mein `tenant_id` token se. LiftCo ka admin CoolAir ke customer ko pin kare toh 404. LiftCo ka map khali.
Technician ka route sirf uske apne visits (EXISTS subquery assignment pe). Ye sab test mein check kiya.

## 7. Ek purana flaky test pakda
"Forgot password" browser test kabhi-kabhi fail hota tha. Wajah: link click karne ke baad naya page aane se pehle
hi test ne "Organization code" field bhar diya, jo **login page** ka field tha (dono pages pe same label).
Fix: pehle naye page ki heading ka wait, phir fill. Seekh: flaky test ko "transient" bol ke ignore mat karo, wajah dhoondo.

## Interview mein kaise bolein
"Location feature privacy-first banaya: opt-in sharing, sirf latest position (upsert on composite key), stop pe
delete, server-side timestamps, aur bina third-party geocoding ke site pins. Leaflet lazy-loaded hai, aur map ke
saath text list hai accessibility ke liye."
