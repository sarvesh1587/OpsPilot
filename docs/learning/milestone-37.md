# Milestone 37 walkthrough: job photos, files aur customer signature

## 1. File kahan rakhein: database mein ya bahar?
Photo ke bytes database mein (`bytea`) rakh sakte the, par DB backup bhaari ho jaata, aur har photo DB connection
pakad ke rakhti. Isliye **bytes bahar, details andar**:
- Table `work_order_attachments` (V18): naam, type, size, SHA-256, `storage_key`, kisne upload kiya.
- Bytes `FileStorage` interface ke peeche. Abhi `LocalFileStorage` (ek folder, `OPSPILOT_STORAGE_DIR`). Kal S3 lagana
  ho toh sirf naya class likhna hai: `put / get / delete`. Rules wala code nahi badlega. Isko interview mein
  "dependency inversion" ka real example bolo.
- Folder mein file pehle temp naam se likhte hain, phir **atomic move**: aadhi likhi file kabhi asli naam se nahi dikhti.

Dhyaan do (honest gap): AWS Fargate ka disk har deploy pe naya hota hai. Wahan uploads kho jaayenge, isliye AWS pe
asli customers se pehle S3 implementation chahiye. Ye D-078 aur `app.tf` mein likha hai.

## 2. Path traversal se bachao
User ka file naam `../../etc/passwd` ho sakta hai. Hum us naam ko **path banane mein use hi nahi karte**:
key server banata hai `tenant/job/attachment-id.jpg`. Upar se `resolve()` check karta hai ki final path root folder ke
andar hi hai. File naam sirf screen pe dikhane ke liye saaf karke rakhte hain (`cleanName`, uska test bhi hai).

## 3. File ka type: naam pe bharosa nahi, bytes pe
Koi HTML page ko `cat.jpg` naam de ke upload kare, aur hum use `text/html` ki tarah serve karein, toh woh hamari site
pe JavaScript chala sakta hai (stored XSS). Isliye:
- Type file ke **pehle bytes** (magic bytes) se: JPEG `FF D8 FF`, PNG `89 50 4E 47`, PDF `%PDF-`, WebP `RIFF....WEBP`.
- Download pe `X-Content-Type-Options: nosniff` (browser khud type guess na kare), `Content-Security-Policy: sandbox`
  (file page ki tarah chal hi na sake), aur PDF hamesha download (`attachment`), sirf photos `inline`.
Test `fileTypeComesFromTheBytesNotTheNameOrHeader` yahi saabit karta hai.

## 4. Kaun kya kar sakta hai: ek jagah
Rules URL pe nahi, `AttachmentService` mein ek `Access` record se:
| Kaun | Dekhna | Daalna | Hatana |
|---|---|---|---|
| Office (admin/manager) | sab | photo, file, signature | sab |
| Technician (job pe hai) | sab | photo; signature job start hone ke baad | sirf apni photo, job khula ho tab |
| Customer login | apni company ke job ki photos + signature | kuch nahi | kuch nahi |
Baaki sab ko **404**, jaise job hai hi nahi. 403 dete toh attacker ko pata chal jaata ki ye id exist karti hai.
Doosri organization, doosra technician aur doosra customer: teeno ka test ek saath hai.

## 5. Transaction aur file: dono saath
DB rollback ho sakta hai, file system ka rollback nahi hota. Isliye:
- Upload: pehle row insert, phir file likho. Agar baad mein kuch fail hua toh `afterCompletion` mein file delete.
- Delete: row hatao, file **commit ke baad** hatao (`afterCommit`). Pehle hata dete aur commit fail hota, toh row bachi
  rehti par file gayab.

## 6. Frontend ki teen baatein
- **Photo chhoti karo**: phone ki photo 6 MB. `createImageBitmap` + canvas se 1600 px JPEG banate hain, ~300 KB.
  Dukaan ke 4G pe bhi jaldi jaata hai.
- **Signature pad**: `<canvas>` pe pointer events (`pointerdown/move/up`), `touch-action: none` taaki ungli se sign
  karte waqt page scroll na ho. PNG banake signer ke naam ke saath bhejte hain. Pad dark mode mein bhi safed, kyunki
  signature ek document hai.
- **Photo dikhana**: `<img src>` access token nahi bhej sakta. Isliye axios se blob laate hain, `URL.createObjectURL`,
  aur component hatne pe `revokeObjectURL` (warna memory leak).
- Axios ka default header `application/json` hai; FormData ke saath woh form ko JSON bana deta. Isliye upload pe
  `Content-Type: multipart/form-data` dete hain, browser khud boundary jod deta hai.

## Practice task
Ek "hide from customer" option banao: office kisi photo ko internal mark kare (`customer_visible` column), aur
customer ki list mein woh na aaye. Test likho ki customer us photo ka content URL kholne pe bhi 404 paata hai.
