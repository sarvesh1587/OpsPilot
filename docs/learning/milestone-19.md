# Milestone 19 walkthrough: office screens for requests, jobs and the schedule

Ab office ka asli kaam screen par: customer ka call aaya → request log → approve → job banao → technician lagao →
time set karo → week board par dekho.

---

## 1. Time zone: sabse chhupa hua bug

Browser ka `new Date('2026-12-01T10:00')` **browser ke zone** mein padhta hai. Manager Dubai mein hai toh "10:00"
Dubai ka ban jayega, aur Pune ke customer ke ghar technician 11:30 pe pahunchega. Isliye (D-058):

```
input "2026-12-01T10:00" + zone "Asia/Kolkata"  ──zonedToUtcIso──>  "2026-12-01T04:30:00.000Z"  ──> API
API "2026-12-01T04:30:00Z"                        ──formatDateTime(tz)──>  "Dec 1, 2026, 10:00 AM"
```

Conversion trick (`shared/time.ts`): pehle wall-clock ko UTC maan lo, `Intl` se poochho "is instant pe us zone mein
ghadi kya dikhati hai", difference = offset, ghata do. DST waale zones ke liye ek baar aur check. Library nahi chahiye.

Backend pehle se UTC instants store karta hai (`timestamptz`), isliye frontend ko bas zone chahiye tha: `/me` mein
`tenant.timeZone` add kiya.

## 2. Week board ka math

Week = Monday 00:00 se agle Monday 00:00, **organization ke zone mein**, phir UTC mein convert karke `from`/`to`.
India ke liye Monday 23 Nov 00:00 = 22 Nov 18:30Z. Test yahi check karta hai. Ek visit jo raat 11 se subah 2 tak hai,
do din ke cells mein dikhti hai (start day se end day tak; end exclusive isliye `end - 1ms`).

## 3. Optimistic locking, UI mein dikhna

Do tabs, same job. Tab 2 ne title badla (version 4). Tab 1 abhi bhi version 3 bhej raha hai → `409` → screen par
"Someone else changed this in the meantime". Bina iske, tab 1 chupchaap tab 2 ka change mita deta.

## 4. UI hint vs backend rule

"busy" label sirf madad hai (`/schedule/available-technicians`). Asli rule backend mein: busy technician assign karo
toh backend mana karta hai: "already booked on WO-000001". Browser test ne yahi kiya. UI ko kabhi akela guard mat maano.

## 5. Testing tips
- Fake time: `vi.useFakeTimers({ toFake: ['Date'] })` + `setSystemTime`, sirf Date fake, warna React Query ke timers
  ruk jaate hain.
- jsdom mein `<dialog>.showModal` nahi hai: chhota polyfill `test/setup.ts` mein.

---

## Practice tasks
1. Schedule board par "Unassigned" row ke visits ko click karke seedha "Add technicians" dialog kholo.
2. Work order list mein "Not scheduled" filter add karo (backend mein param chahiye hoga: pehle API doc likho).
3. `zonedToUtcIso` ke liye test likho `America/New_York` mein DST change wale din (8 Mar 2026, 02:30 exist nahi karta).
   Kya hona chahiye?

## Interview questions
- Database mein time UTC mein kyun? Display kis zone mein, aur kaun decide karta hai?
- `datetime-local` input aur `Date` object mein kya farak hai?
- Optimistic vs pessimistic locking: form-based apps mein optimistic kyun?
- Frontend validation aur backend validation dono kyun chahiye?
- Calendar library kab lena chahiye, kab plain table kaafi hai?
