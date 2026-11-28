# Milestone 41 walkthrough: Razorpay se online payment (TEST mode)

## 1. Flow ek line mein
Server order banata hai -> browser Razorpay ki window kholta hai -> customer pay karta hai -> browser ko
`payment_id + signature` milta hai -> server signature check karke invoice pe payment likhta hai.
Saath mein Razorpay webhook bhi bhejta hai, agar customer ne page beech mein band kar diya.

## 2. Signature kyun?
Browser kuch bhi bhej sakta hai ("maine pay kar diya, ye lo pay_123"). Isliye Razorpay ek signature deta hai:
`HMAC-SHA256(order_id + "|" + payment_id, key_secret)`. Secret sirf hamare server ke paas hai, toh koi nakli
signature nahi bana sakta. Compare `MessageDigest.isEqual` se (constant time), taaki timing se guess na ho.
Webhook ka signature raw body pe hota hai, alag webhook secret se. Isliye controller `byte[]` leta hai: JSON parse
karke wapas banaoge toh bytes badal jaate hain aur signature match nahi hoga.

## 3. Ek hi baar record (idempotency)
Checkout aur webhook dono aa sakte hain, ek saath bhi. Dono `settle()` pe aate hain jo:
1. `online_payments` row `FOR UPDATE` lock karta hai,
2. status CREATED hai tabhi invoice pe payment likhta hai, warna pehle wala jawab hi lauta deta hai.
DB mein `provider_payment_id` UNIQUE bhi hai: code galti kare toh bhi do baar nahi likhega.

## 4. Tenant kahan se?
Webhook mein koi login nahi hota. Toh organization kahan se? **Hamari apni row se** (order id se dhoondo). Webhook
body ke `notes` pe kabhi bharosa nahi. Wahi purana rule: tenant hamesha trusted jagah se.

## 5. Paisa aaya par fit nahi hua
Customer ne order banaya (118), tab tak office ne 50 cash likh diya. Ab 118 aaya par balance 68 hai.
Zabardasti likhte toh invoice "overpaid" ho jaata. Isliye status REVIEW, aur office ko notification: Razorpay mein
dekho, refund ya adjust karo. Paisa ka hisaab kabhi chhupana nahi.

## 6. Safety: sirf test mode
- Keys sirf environment variables se. `.env.example` mein khali.
- `rzp_live_` key mili toh start pe refuse: is build se galti se bhi asli paisa nahi katega.
- Key secret kabhi browser ko nahi jaata (test check karta hai).

## 7. Test kaise kiya bina keys ke?
Backend test mein ek chhota fake Razorpay server (JDK `HttpServer`) chalaya, aur `base-url` usko point kiya.
Signatures test hi bana leta hai kyunki fake secret pata hai. Frontend test mein `window.Razorpay` ki jagah ek fake
class. Asli Razorpay test server pe check abhi baaki hai: uske liye tumhari test keys chahiye.

## Interview mein kaise bolein
"Payment flow mein client pe trust nahi: server-side order, HMAC signature verification, webhook as a second source,
dono ek locked idempotent settle pe. Tenant webhook se nahi, apne stored order se. Mismatch pe auto-correct nahi,
office ko review."
