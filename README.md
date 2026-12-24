# Çabuk Not

Yazdığın cümleyi alarm, yapılacak ya da fikir olarak kendisi ayıran Android not uygulaması. Tamamı Kotlin; ek kütüphane yok, internet izni yok.

## Kurulum

1. Telefonda [son sürümün APK'sını indir](https://github.com/YuerErg/cabuk_not/releases/latest/download/CabukNot.apk).
2. İndirilen dosyaya dokun. Android sorarsa tarayıcıya "bilinmeyen uygulama yükleme" izni ver.
3. Yeni sürümü eskisinin üstüne kur; uygulamayı silersen notlar da silinir.

Android 8.0 ve üstü gerekir.

## Ne yazınca ne olur

| Yazılan | Sonuç |
|---|---|
| `mehmeti ara 15.00`, `saat 15'te ara`, `akşam 8'de ara` | Sıradaki o saate alarm |
| `yarın 9.30 toplantı`, `salı 14.00 ders`, `12 mayıs 10.00 sınav` | O güne alarm |
| `10 dk sonra çay`, `1 saat 30 dk sonra fırın`, `yarım saat sonra ara` | O kadar süre sonrasına alarm |
| `ekmek al`, `ekmek 12.50 tl` | Yapılacak |
| `fikir yeni proje` | Fikir |

- Ne anlaşıldığı, eklemeden önce kutunun altında yazar. Alarm istemiyorsan "Alarmsız"a dokun.
- "Saat 8" gibi söylenen saatlerde sıradaki 8 alınır. 1 ile 6 arası öğleden sonra sayılır; gece için "gece 3" ya da "03.00" yaz.
- Tekrarlayan alarm yoktur.

## Alarm

- Kilit ekranında tam ekran açılır. Ses kısık başlayıp dokuz saniyede açılır.
- Aynı anda gelen alarmlar tek ekranda toplanır, birlikte susar ya da birlikte ertelenir (5 dakika).
- On dakika susturulmazsa durur ve "Kaçırılan alarm" bildirimi kalır. Telefon kapalıyken geçen alarmlar da böyle bildirilir.
- Telefon yeniden başlayınca, kilit açılmadan da çalar.
- Ayarlar > Uygulamalar > "Zorla durdur" bütün alarmları keser; uygulama bir kez açılınca yeniden kurulurlar.

## Kod

| Klasör | İçerik |
|---|---|
| `core` | Cümle çözücü ve kurallar; Android'e bağlı değil, birim testleri var |
| `data` | Notların kaydı |
| `alarm` | Alarm kurma, çalma, bildirimler |
| `ui` | Görünüm parçaları |

Notlar Android'in kendi yedeğine dahildir; istenmezse `AndroidManifest.xml` içinde `allowBackup` `false` yapılır.

`app/sideload.keystore` repoyu gören herkese açık bir imza anahtarıdır; yalnızca güncellemenin eskisinin üstüne kurulabilmesi içindir.

## Lisanslar

Yazı tipi Manrope (`licenses/Manrope-OFL.txt`), simgeler Material Symbols (`licenses/Material-Symbols-Apache-2.0.txt`).
