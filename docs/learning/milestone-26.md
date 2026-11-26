# Milestone 26 walkthrough: platform screens

## 1. Platform admin ka role chhota kyun?
SUPER_ADMIN organizations bana sakta hai, suspend kar sakta hai, bas. Kisi company ke customers, invoices nahi dekh
sakta (D-023). Agar platform account hack ho jaye toh bhi customer data bahar nahi jaata. Least privilege.

## 2. Suspend = soft switch
Suspend karne par data delete nahi hota; logins aur refresh turant band, already-issued access token max 15 minute.
Isliye confirmation dialog mein yahi likha hai.

## 3. Login error kuch nahi batata
Suspended org ka user login kare toh bhi "Organization, email or password is not correct". Alag message dete toh
attacker jaan leta ki "demo" naam ki org exist karti hai (enumeration).

## Practice tasks
1. Organization detail par "Resend admin invitation" (backend endpoint pehle design karo).
2. Time zone select ko searchable banao (400+ options).

## Interview questions
- Multi-tenant SaaS mein platform operator ko customer data kyun nahi dikhna chahiye? Support ke liye kya karoge?
- User/organization enumeration kya hai, kaise rokte ho?
