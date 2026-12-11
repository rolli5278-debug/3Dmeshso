# 3D Market — 3D modellar savdosi uchun mobil ilova (Android, Java + XML)

Oflayn sinov versiyasi 1.0. Internet talab qilinmaydi: barcha ma'lumotlar telefonning o'zida (SQLite) saqlanadi.

## Kirish ma'lumotlari

Barcha rollar **yagona login oynasi** orqali kiradi; rol hisobga qarab avtomatik aniqlanadi.

| Rol | Login | Parol | Izoh |
|---|---|---|---|
| **Admin** | `admin` | `Admin#2026` | Login ekranida ko'rsatilmaydi. Birinchi kirishda yangi parol o'rnatish majburiy |
| Sotuvchi | `sotuvchi` | `sotuvchi123` | Aziz Karimov, 5 ta demo kartochka |
| Sotuvchi | `dilnoza` | `dilnoza123` | Dilnoza Rahimova, 4 ta demo kartochka |
| Xaridor | `xaridor` | `xaridor123` | Jasur Aliyev, 1 ta sotib olingan model |
| Xaridor | `malika` | `malika123` | Bo'sh hisob |

Yangi xaridor yoki sotuvchi "Hisob yaratish" orqali ro'yxatdan o'tadi. Admin hisobini faqat admin yaratadi.

## Imkoniyatlar

**Sotuvchi**
- 3D model fayli (OBJ, STL, GLB, glTF, FBX, PLY, 3DS, DAE, BLEND, ZIP), rasm, nom, kategoriya, narx (yoki "Bepul") va tavsif bilan kartochka yaratadi
- Kartochkani tahrirlaydi, katalogdan yashiradi yoki o'chiradi (PopupMenu)
- Statistika: kartochkalar, sotuvlar, daromad
- Yuklangan OBJ/STL modelni joylashdan oldin 3D ko'rinishda tekshiradi

**Xaridor**
- Katalog: qidiruv, Hammasi/Bepul/Pullik filtrlari, kategoriya va saralash
- Kartochka: rasm ↔ interaktiv 3D ko'rinish (aylantirish, kattalashtirish), to'liq ekranli 3D ko'ruvchi
- Savatcha: qo'shish/olib tashlash (Snackbar orqali "Qaytarish"), test to'lov
- Bepul modelni darhol yuklab oladi → `Download/3D Market/` papkasiga saqlanadi
- Yuklamalar ro'yxati, profil, parolni o'zgartirish

**Admin**
- Barcha foydalanuvchilar: qidiruv, rol bo'yicha filtr, qo'shish, tahrirlash, rolni o'zgartirish, bloklash/blokdan chiqarish, parolni tiklash, o'chirish
- Barcha kartochkalar: ko'rish, tahrirlash, yashirish, o'chirish
- Statistika: foydalanuvchilar, kartochkalar, sotuvlar, aylanma, yuklashlar
- Sinov ma'lumotlarini boshlang'ich holatga qaytarish

**Mobil UI elementlari:** Toolbar (ActionBar sifatida, menyular bilan), Snackbar (amal tugmasi, surib yopish), ToastBar (yuqoridan chiquvchi rangli bildirishnoma), Toast, pastki navigatsiya + savatcha badge, FAB, chiplar, segmentli boshqaruv, tablar, ViewFlipper, GridView/ListView, AlertDialog, PopupMenu, Spinner, Switch, RadioGroup, ProgressBar, bo'sh holat (empty state) ekranlari, Splash ekran.

**3D ko'ruvchi:** OpenGL ES 2.0 (GLSurfaceView), OBJ va STL (ASCII/binar) o'qish, silliq normallar, uch nuqtali yoritish, pol to'ri, avto aylanish, rang tanlash, ikki marta bosib qayta tiklash.

## APK yig'ish (Android Studio)

1. Android Studio (Koala yoki yangiroq) da **File → Open** → `3DModelMarket` papkasini tanlang
2. Gradle sinxronlanishini kuting (birinchi marta Gradle 8.7 va Android Gradle Plugin 8.5.2 yuklab olinadi — internet kerak; keyin oflayn ishlaydi)
3. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**
4. Tayyor fayl: `app/build/outputs/apk/debug/app-debug.apk`

Yoki terminalda: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).

Eslatma: Gradle 8.7 uchun JDK 17–21 kerak (JDK 22+ bilan ishlamaydi). Android Studio ichidagi JBR mos keladi.

Tashqi kutubxonalar ishlatilmagan — faqat Android SDK (JUnit faqat unit testlar uchun). minSdk 24 (Android 7.0), targetSdk 34.

Unit testlar: `gradlew.bat testDebugUnitTest` (parol xeshi, `app/src/test`).

Sinov hisoblari ro'yxati login ekranida faqat **debug** versiyada ko'rinadi. Release APK debug kaliti bilan imzolanmaydi — tarqatishdan oldin o'z keystore'ingiz bilan imzolang.

## Muqobil: SDK'siz yig'ish (`offline-build/`)

`offline-build/build.sh` — Android SDK va Gradle'siz yig'ish zanjiri: `aapt_lite.py` (shu loyiha uchun yozilgan resurs kompilyatori: binar XML + resources.arsc + R.java), `javac`, `dx` (DEX) va `apk_pack_sign.py` (zip alignment + APK Signature Scheme v2). Kerak: JDK, Python 3 + `cryptography`, `android.jar` (API 30) va `dx`.

```
ANDROID_JAR=/path/android.jar DX_CLASSES=/path/dx ./offline-build/build.sh
```

## Loyiha tuzilmasi

```
app/src/main/
├── AndroidManifest.xml
├── java/uz/model3d/market/
│   ├── SplashActivity, LoginActivity, RegisterActivity
│   ├── BuyerActivity, ProductDetailActivity, ViewerActivity
│   ├── SellerActivity, EditProductActivity, AdminActivity, BaseActivity
│   ├── data/   Db (SQLite), User, Product, Session, Seeder (demo ma'lumotlar)
│   ├── gl/     ModelViewerView, ModelRenderer, ModelLoader (OBJ/STL), Mesh
│   ├── ui/     SnackBar, ToastBar
│   └── util/   FileUtil, ImageLoader, Hash (PBKDF2-HMAC-SHA256), Fmt
├── res/  layout (28), drawable (vektor ikonlar, shape/ripple), values, color, menu
└── assets/demo/  9 ta demo 3D model (.obj) va ularning rasmlari (.png)
```

Parollar bazada ochiq holda emas: tuz (salt) bilan PBKDF2-HMAC-SHA256 (40 000 iteratsiya) xesh ko'rinishida saqlanadi. Eski versiyadagi xeshlar foydalanuvchi kirganda avtomatik yangilanadi. 5 ta xato urinishdan keyin login 30 soniyaga bloklanadi.

Tuzatishlar ro'yxati: [TUZATISHLAR.md](TUZATISHLAR.md).
