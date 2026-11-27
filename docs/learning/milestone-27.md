# Milestone 27 walkthrough: demo data + browser tests

## 1. Demo data API se kyun, SQL se kyun nahi?
SQL `INSERT` se data daalna fast hai, par woh saare rules bypass kar deta hai: role check, tenant_id token se aana,
stock minus mein na jaana, invoice number bina gap ke. Script har kaam usi role se karta hai jo real life mein karega
(customer request bhejta hai, manager approve karta hai, technician part use karta hai). Bonus: agar API toot gayi toh
seed script bhi toot jayega, matlab ek free smoke test.

## 2. Safety guards
- Sirf `localhost` pe chalega: galti se kisi real server pe fake data nahi jayega.
- Org already hai toh ruk jaata hai: duplicate data chupke se nahi banta.
- Password `.env` se aata hai, code mein nahi. Emails `.example` pe khatam hote hain: yeh domain kabhi real inbox
  nahi hota (RFC 2606), toh SMTP on ho tab bhi kisi ko mail nahi jayega.

## 3. Unit test vs component test vs end-to-end test
- Unit/component (Vitest, jsdom): ek screen ka logic, API mock. Milliseconds. Bahut saare likho.
- End-to-end (Playwright): asli browser, asli backend, asli database. Seconds. Kam likho, sirf important flows.
Test pyramid: neeche bahut fast tests, upar thode slow par "poora system chal raha hai" wale.

## 4. Har run nayi organization
Tests ek doosre ka data na bigaadein, isliye global setup har run mein `e2e<time>` naam ki nayi org banata hai.
Yahi multi-tenancy ka fayda bhi dikhata hai: same database, alag org, koi takkar nahi.

## 5. Test jo fail hi na ho sake, woh bekaar hai
Maine jaan bujhkar expectation galat ki ("Paid in full"), test fail hua, phir wapas theek kiya. Ise mutation check
kehte hain. Ek trap bhi mila: `expect(page).toHaveURL(/work-orders/)` turant pass ho jaata hai kyunki redirect hone
se pehle URL wahi hota hai. Isliye assertion woh likho jo redirect ke *baad* hi sach ho (`/app` + "Hello").

## Practice tasks
1. Ek e2e test likho: technician job start karke part use kare aur complete kare; phir manager ko "Completed" dikhe.
2. CI workflow mein e2e job add karo: Postgres service, backend jar background mein, `readyz` ka wait, phir `npm run e2e`.
3. Seed script mein `--reset` flag ka design socho. Kya delete karna safe hai? (Hint: organization delete endpoint hai hi nahi, kyun?)

## Interview questions
- Flaky e2e tests ke common reasons kya hain, aur Playwright ke auto-waiting locators kaise help karte hain?
- Test data isolation ke 3 tareeke batao (fresh tenant, transaction rollback, database per test). Trade-offs?
- Test pyramid kya hai? Sirf e2e tests likhne mein kya problem hai?
