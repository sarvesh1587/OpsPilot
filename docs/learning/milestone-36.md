# Milestone 36 walkthrough: GST invoice print aur CSV export

## 1. PDF kaise banta hai (bina PDF library ke)
Invoice ka ek alag print page hai: `/print/invoices/:id`. Usme sirf invoice ki A4 sheet hai, app ka menu nahi.
CSS mein `@page { size: A4; margin: 14mm }` aur `print:hidden` jaise Tailwind classes. "Print or save as PDF" dabao,
browser ka print dialog khulta hai, wahan "Save as PDF" chuno. File ka naam page ke title se aata hai, isliye
title "Cool Air Services INV-000042" set karte hain.

Server pe PDF library kyun nahi? Ek aur dependency (security patches, fonts, Hindi/₹ support) aur jo screen pe dikhta
hai wahi PDF mein. Jab invoices automatic email karne honge tab server-side PDF chahiye hoga, abhi nahi.

## 2. GST invoice mein kya chahiye
Company ka naam, address, **GSTIN**, invoice number aur date, customer ka naam/address (B2B ho toh customer ka GSTIN),
har line pe tax rate aur tax amount, total. Isliye V17 mein `tenants.address/tax_id/invoice_note` aur
`customers.tax_id` add kiye. Organization details sirf ADMIN badal sakta hai (`/app/settings/organization`).

Draft invoice pe bada "DRAFT" watermark: koi galti se draft customer ko na bhej de. Customer ke internal notes
print mein kabhi nahi aate (test bhi hai).

## 3. CSV export
`/api/v1/exports/customers.csv` jaisa endpoint. Teen baatein:
- **BOM** (`﻿`) file ke shuru mein: iske bina Excel "Café" ko "CafÃ©" dikhata hai.
- **Quoting**: comma, quote ya new line wale cell `"..."` mein, andar ke `"` double.
- **CSV injection**: agar koi customer ka naam `=HYPERLINK("http://evil","click")` rakh de, Excel use formula ki tarah
  chala dega. Isliye `= + - @` se shuru hone wale text ke aage `'` lagate hain. Interview mein ye zaroor bolna.
Rows ek ek karke stream hote hain (`jdbc.query` + callback), toh 1 lakh rows bhi memory mein ek saath nahi aate.

## 4. Download button
Normal `<a href>` link access token nahi bhej sakta (token memory mein hai, cookie mein nahi). Isliye button axios se
file `blob` ki tarah laata hai, `URL.createObjectURL` se temporary link banata hai aur click karta hai.

## Practice task
Assets (equipment) ka export add karo: `case "assets"`, SQL with `tenant_id = ?`, ek test jo dikhaye ki doosri
organization ka asset file mein nahi aata.
