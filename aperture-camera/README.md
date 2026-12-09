# Photon — MAX v4

Paket: com.photon.camera · minSdk 24 · targetSdk 34 · 0 kutubxona

## TUZATISHLAR
1. Foto burilish: orqa (orient-deg+360)%360, old (orient+deg)%360.
   Qayta ishlovda EXIF o'qilib FIZIK buriladi. Override 0/90/180/270 majburlaydi.
2. Video: IDLE/STARTING/REC/PAUSED/STOPPING mashinasi + 900ms guard.
   Stop yangi yozuv ochmaydi. Pauza/davom ishlaydi (API24+).
3. MAX piksel: picturePref=0 sensor eng katta o'lchami; JPEG 97%.
4. Video 4K->FHD->HD fallback; orientation hint to'g'ri formula + override.
5. Yangi: pinch-zoom, jonli gistogramma, uzun bosish 5 seriya, ekran-flash,
   qurilma rang effektlari, audio toggle, galereya info.
6. Ikonka: metall halqa + shisha + 8 parrak; 3 uslub; barcha zichlik + feature.

## QURISH
Builder yoki GitHub (Actions -> APK yigish -> Run) yoki Android Studio.
dependencies bo'sh — duplicate class imkonsiz. keystore ZIP ichida.

## HALOL
Legacy API: bokeh/night-extension yo'q; ISO/4K qurilmaga bog'liq.
Avto burilish noto'g'ri bo'lsa sozlamalarda override tanlang.
