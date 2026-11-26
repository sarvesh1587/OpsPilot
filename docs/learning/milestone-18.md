# Milestone 18 walkthrough: closing backend gaps

Milestones "done" hone ke baad bhi har dev-log mein "Pending" tha. Yeh milestone un mein se teen asli gaps band karta
hai: ek untested design, ek badhti hui table, aur ek missing feature.

---

## 1. Deadlock: "design se safe" ko test se prove karna

Transfer A→B aur B→A ek saath: T1 ne A lock kiya, B chahiye; T2 ne B lock kiya, A chahiye → deadlock, PostgreSQL ek ko
error deta hai. Hamara rule (D-036): dono rows hamesha **warehouse id ke order** mein lock hoti hain, direction kuch bhi ho.

Test: 20 transfers A→B aur 20 B→A, `CountDownLatch` se ek hi pal mein shuru. Result: 40/40 `201`, totals same (100/100),
80 ledger rows. `CountDownLatch` kyun? Bina iske threads ek-ek karke start hote aur overlap shayad hi hota; latch sabko
ek saath chhodta hai.

## 2. Cleanup jo security tod sakta tha

Naive: `DELETE FROM refresh_tokens WHERE expires_at < now()`. Problem: rotation mein purane tokens family ka hissa hain.
Agar chor ne purana token chura liya aur hum us row ko delete kar dein, toh reuse "unknown token" dikhega, "reused"
nahi, aur family revoke nahi hogi. Isliye: **poori family** sirf tab delete jab uska sabse naya token bhi expire ho
chuka ho (+1 din grace). SQL: `GROUP BY family_id HAVING max(expires_at) < ?`.

## 3. Invitation email bina secret store kiye

Outbox mein link ka matlab: DB mein ek chalne wala password-setup link plain text mein. Solution: outbox mein
`{{SETUP_LINK}}` placeholder; worker bhejte waqt naya token banata hai (hash DB mein, raw sirf memory/email mein).

```
invite ──tx──> users(INVITED) + user_invitations(hash1) + email_outbox(kind=INVITATION, body="...{{SETUP_LINK}}...")
worker ──tx──> user_invitations(hash2) ; send(body with raw2) ; row SENT   (body in DB unchanged)
```
Do links valid? Haan, lekin pehla use hote hi user ACTIVE, baaki sab refuse. Agar email jaane se pehle hi user ne
password set kar diya → email `CANCELLED`.

---

## Practice tasks
1. Transfer test se lock-order wala sort hata ke chalao (sirf local, commit mat karna). Kya hota hai? Error message kya hai?
2. Cleanup ke liye index sochiye: `refresh_tokens` 10 lakh rows ho toh `GROUP BY family_id` kaisa chalega?
3. Invitation email ka HTML version banao (plain text bhi rakho). Spring Mail mein multipart kaise?

## Interview questions
- Deadlock kya hai, PostgreSQL use kaise detect karta hai, aur application kaise avoid karti hai?
- Concurrency test reliable kaise banate ho? (latch, enough iterations, timeouts)
- Refresh token rotation mein reuse detection kaise kaam karta hai?
- Outbox mein secrets kyun nahi rakhne chahiye? Alternatives?
