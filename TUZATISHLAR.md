# Tuzatishlar

Loyiha emulatorda (Android 16 / API 36) qo'lda tekshirildi. Topilgan xatolar tuzatildi. Skrinshotlar: `docs/screenshots/`.

## 1-bosqich: jiddiy xatolar

| # | Xato | Tuzatish | Fayl |
|---|---|---|---|
| 1 | To'lov paytida ekran burilsa, ilova yopilardi (`IllegalArgumentException: not attached to window manager`) | `onDestroy()` kechiktirilgan to'lovni bekor qiladi va dialogni yopadi | `BuyerActivity.java` |
| 2 | Kartochka o'chirilsa, xaridorlarning sotib olgan modellari ham o'chardi | Sotilgan kartochka arxivlanadi (`products.deleted`, DB v2, ma'lumotni saqlovchi migratsiya). Sotuvi bor sotuvchini o'chirish taqiqlangan | `Db.java`, `SellerActivity.java`, `AdminActivity.java` |
| 3 | Savatchadagi yashirilgan mahsulot to'lovda jimgina yo'qolardi | Savatchada "Sotuvda emas" deb ko'rinadi va summaga kirmaydi. Faqat mavjudlari sotib olinadi | `Db.java`, `BuyerActivity.java` |
| 4 | Admin ekranidagi yashirin `+` tugmasi pastki kartochka menyusini to'sardi | Yashirilganda `GONE` qilinadi | `AdminActivity.java` |
| 5 | Katalog ustunlari qotirilgan edi (2) | `auto_fit`: telefonda 2, landshaft/planshetda 4+ | `page_catalog.xml` |

## 2-bosqich: qolgan xatolar

| # | Xato | Tuzatish | Fayl |
|---|---|---|---|
| 6 | Toolbar sarlavhasi doim "3D Market" edi | Sarlavha Activity va ActionBar orqali beriladi | `BaseActivity.java` |
| 7 | Qayta yuklab olishda `nom.obj (1)` paydo bo'lib, kengaytma buzilardi | Mavjud fayl ustidan yoziladi. Xatoda yarim yozuv o'chiriladi. Oqimlar yopiladi | `FileUtil.java` |
| 8 | Matn o'zgarsa, chiqishda ogohlantirish yo'q edi | Nom/narx/tavsifga `TextWatcher` qo'shildi | `EditProductActivity.java` |
| 9 | Buzuq OBJ/STL saqlanardi, xato xom Java matnida chiqardi | Fayl tanlanganda tekshiriladi va rad etiladi. Xabarlar o'zbekcha | `EditProductActivity.java`, `ModelViewerView.java` |
| 10 | 3D model kadrga sig'masdi | Kamera masofasi modelning chegaraviy sferasi bo'yicha hisoblanadi | `ModelRenderer.java` |
| 11 | Snackbar pastki tugmalarni yopardi | Pastki panel balandligiga ko'tariladi | `ProductDetailActivity.java` |
| 12 | Ekran burilganda tab va tanlangan fayllar yo'qolardi | `onSaveInstanceState` | `BuyerActivity.java`, `AdminActivity.java`, `EditProductActivity.java` |
| 13 | Ro'yxatdan o'tgach ikki xil xabar chiqardi | Ortiqcha `Toast` olib tashlandi | `RegisterActivity.java` |
| 14 | Demo qatordagi "Kirish" so'zi chalg'itardi | "To'ldirish" | `item_demo_account.xml` |
| 15 | Parol maydonlari monospace shriftda edi | `fontFamily="sans-serif"`, "ko'rsatish" almashganda ham shrift saqlanadi | layoutlar, `LoginActivity.java` |
| 16 | Saralash spinneri chetda ekani sezilmasdi | Chiplar qatorida "fading edge" | `page_catalog.xml` |

## Xavfsizlik

| # | Muammo | Tuzatish |
|---|---|---|
| S1 | Admin paroli kodda ochiq | Standart parol bilan birinchi kirishda yangi parol (kamida 8 belgi) o'rnatish majburiy |
| S2 | Demo login/parollar release'da ham ko'rinardi | Faqat `BuildConfig.DEBUG` da ko'rsatiladi |
| S3 | `allowBackup="true"` | `false` |
| S4 | Release debug kaliti bilan imzolanardi | Olib tashlandi (o'z keystore bilan imzolash kerak) |
| S5 | SHA-256 × 2000 | PBKDF2-HMAC-SHA256, 40 000 iteratsiya. Eski xeshlar kirishda avtomatik yangilanadi |
| S6 | Xesh oddiy `equals` bilan solishtirilardi | `MessageDigest.isEqual` |
| S7 | Login urinishlariga cheklov yo'q edi | 5 ta xatodan keyin 30 soniya kutish |
| S9 | Vaqtinchalik parol `parol` + 4 raqam (`Random`) edi | `SecureRandom`, 10 belgi |

**Ataylab qoldirilgan:**
- **S8** — "Hisob bloklangan" xabari faqat to'g'ri paroldan keyin chiqadi. Bu odatiy amaliyot: bloklangan egasi sababini bilishi kerak.
- **S10** — sessiya `user_id` sifatida saqlanadi. Ilova to'liq oflayn va ma'lumot faqat shu qurilmada, `allowBackup=false`.

## Tekshiruvlar
- `gradlew.bat assembleDebug testDebugUnitTest` — BUILD SUCCESSFUL, ogohlantirishsiz. 4 ta unit test o'tdi (PBKDF2 standart test vektorlari, eski xesh migratsiyasi).
- Emulatorda qo'lda tekshirildi:
  - eski ma'lumotlar ustiga o'rnatish (DB v1 → v2 va eski xeshlar);
  - toza o'rnatish;
  - yuqoridagi har bir band;
  - `logcat -b crash` bo'sh.

## Ma'lum cheklov
- Landshaft telefonda katalogning qidiruv va filtr paneli balandlikning katta qismini egallaydi.
