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
| `mehmeti ara 15.00`, `akşam 8'de ara`, `sekize çeyrek kala ara`, `saat 1530 toplantı` | Sıradaki o saate alarm |
| `yarın 9.30 toplantı`, `salı 14.00 ders`, `12 mayıs 10.00 sınav`, `12.05 10.00 sınav` | O güne alarm |
| `10 dk sonra çay`, `1 saat 30 dk sonra fırın`, `yarım saate çık` | O kadar süre sonrasına alarm |
| `yarın sabah ara`, `akşam ekmek al` | Günüm'deki saate alarm: sabah 9.00, öğle 12.30, akşam 19.00, gece 22.00 |
| `uyanınca su iç`, `yemekten 15 dk sonra ilaç`, `iş çıkışı market` | Günüm'e eklenen vakte alarm; belli değilse saat düğmeleri çıkar |
| `iftara 10 dk kala pide al`, `her gün akşam ezanında perdeyi çek`, `sahurda ilaç` | Saati sorar, üç saat önerir |
| `her gün 9.00 ilaç`, `hafta içi 7.30 kalk`, `salı ve perşembe günleri 14.00 ders` | Tekrarlı alarm |
| `6 saatte bir ilaç`, `2.30 saatte bir damla`, `her ayın 15'i 10.00 kira` | Tekrarlı alarm |
| `pazartesiden cumaya 8.00 servis`, `pazar hariç her gün 9.00 dükkan` | O günlerde tekrarlı alarm |
| `3 saatte bir bebeği besle gece de` | Gece sessizliğine uymayan tekrar |
| `10 gün boyunca 9.00 ilaç`, `ocak sonuna kadar her cuma 15.00 rapor` | Son günü belli tekrar |
| `her yıl 14 mart 10.00 annemin doğum günü` | Yılda bir tekrar |
| `hafta içi 7.00 hafta sonu 9.00 uyandır` | İki ayrı tekrar |
| `15.00 rapor sadece bildirim`, `20.00de sessizce hatırlat` | Alarm çalmaz, bir kez bildirim gelir |
| `17.00ye kadar faturayı öde`, `en geç 17.00 fatura` | Yarım saat önceye, 16.30'a alarm |
| `düğün cumartesi 19.00da başlıyor, 17.00de hazırlan` | İşin saatine, 17.00'ye alarm; düğün notta yazar |
| `sınav 28 aralık 14.00te, bir gün önce aynı saatte hatırlat` | 27 Aralık 14.00'e alarm |
| `9.00 ve 21.00 ilaç`, `sabah akşam 8.30 ilaç` | İki ayrı alarm |
| `14.00 değil 15.30da doktor`, `toplantıyı 16.00ya çektik` | Yeni saate alarm |
| `15.00'ten 20 dk önce çık`, `yarın 14.00 dişçi 1 saat önce hatırlat` | O kadar önceye alarm |
| `ocağın son iş günü 15.00`, `anneler günü 10.00`, `yılbaşından bir gün önce 16.00` | Hesaplanan güne alarm |
| `çamaşırı at 1 saat sonra as 2 saat sonra topla` | Zincir: üç adım, 1 ve 3 saat sonrasına alarm |
| `ekmek al`, `ekmek 12.50 tl`, `dün 3'te aradım` | Yapılacak |
| `fikir yeni proje`, `balkona küçük bir masa koysak güzel olur`, `balkona hamak iyi fikir` | Fikir |
| `not: 15.00 yazan kâğıt` | Saat olsa da yapılacak |

- Ne anlaşıldığı, eklemeden önce kutunun altında yazar. Alarm istemiyorsan "Alarmsız"a dokun.
- Emin olunmayan cümlede kutunun altında tek bir öneri çıkar: "Yalnızca bildirim olsun mu?", "Fikir mi?" ya da "Yapılacak yap". Dokunmazsan bir şey değişmez; aynı notta iki kez geçilen öneri bir daha sorulmaz.
- Uzun not (üç satır ve üstü ya da uzun bir yazı) olduğu gibi kaydedilir. İçinde saat geçiyorsa alarm kendiliğinden kurulmaz, "Alarm: 5 Ocak 14:00" diye önerilir.
- "Yalnızca bildirim" telefonun kendi bildirim sesiyle bir kez gelir. Telefon sessizdeyken ses çıkarmaz.
- "Duştan sonra", "duştan 10 dk sonra" gibi kişiye göre değişen anlarda saat sorulur.
- "Saat 8" gibi söylenen saatlerde sıradaki 8 alınır. 1 ile 6 arası öğleden sonra sayılır; gece için "gece 3" ya da "03.00" yaz. "7'de uyandır" sabahtır.
- Dinî bayramların günü her yıl değiştiği için tarih olarak yazılmalıdır: "9 mart 10.00".
- Olmuş bir işi ya da başkasının sözünü anlatan cümle ("müdür 9.45'te aradı") alarm kurmaz.
- Dört saatten sık tekrarlar ("2 saatte bir su iç") gece sessizliğinde, yani 23.00-08.00 arasında çalmaz. Saatler sağ üstteki ayar düğmesinden değişir ya da kapatılır; tek bir not için sekmesindeki "Gece de çalsın" açılır.
- Aralıkta noktadan sonraki iki rakam dakikadır: "2.30 saat" 2 saat 30 dakika, "2.5 saat" de öyle.
- Kutu boşken yanındaki düğme mikrofondur: telefonun kendi konuşma penceresi açılır, söylenen beklemeden eklenir. Altta altı saniye ne anlaşıldığı ve "Geri al" durur; saat anlaşılamadıysa "Saat seç" de çıkar. Uygulama mikrofon izni istemez.
- Başka uygulamadaki yazı **Paylaş > Çabuk Not** ile ya da seçilip menüden "Çabuk Not" denerek gelir.
- Ana ekrana "Sıradaki alarm" widget'ı eklenebilir; üzerindeki mikrofon ve artıyla doğrudan not eklenir.

## Uzun not

"Uzun not yaz" tam ekran bir sayfa açar; Fikir sekmesinde aynı düğme "Yeni fikir yaz" olur. Üç satırı ya da 140 harfi geçen notlar da bu sayfada açılır.

- Yazdıkça kaydedilir. İçindeki tarih ve saatlerden kendiliğinden alarm kurulmaz; hatırlatma "Alarm" düğmesinden eklenir ve notun türünü değiştirmez.
- Başlık boş bırakılırsa yazının içinden seçilir. Üstten elle seçilmediyse fikir mi yapılacak mı olduğu da yazıdan anlaşılır.
- "Madde" satırı işaretlenebilir yapar, fikirde nokta koyar. Kartta "3/8 bitti" görünür.
- Okurken alttaki kutudan fikre tarihiyle yeni düşünce, yapılacağa madde eklenir.
- "Düzenle" yazıyı konularına ve maddelerine ayırıp önce gösterir. Başlıklar orada değişir, yanlış bölünen yer "Buradan ayırma" ile birleşir. Kabul edilen notun önceki hali üç nokta menüsünden geri gelir. "Ayrı notlar yap" her konuyu kendi notu yapar.
- Noktasız, virgülsüz uzun yazıda bölünme yeri birkaç kelime kayabilir.

Bunları telefonun içinde çalışan küçük bir Türkçe dil modeli yapar; yazı telefondan çıkmaz. Ana ekrana 60 harften uzun yazılan cümleyi de aynı model okur ve alarm olmadığından eminse saat kurulmaz; "Alarm kur" yine oradadır.

## Zincir not

Birbirini izleyen işler tek notta durur. Süreler not eklendiği an işlemeye başlar.

- Listedeki yuvarlak her adım için bir dilimdir. Basınca sıradaki adım biter ve sonrakinin süresi o andan başlar.
- Hiç basılmasa da her adımın alarmı çalar.
- Sağa kaydırmak bütün zinciri bitirir.
- Önceki adım işaretlenmeden alarm çalarsa ekranda "Şimdi attım, 16:12'de çal" gibi bir düğme çıkar; süreyi baştan başlatır.
- Nota dokununca adımların yazısı ve süresi değişir, adım eklenir ya da silinir, zincir tek nota çevrilir.
- Bölünmesi istenmiyorsa yazarken "Bölme, tek not olsun"a basılır. Emin olunmayan cümlede "2 adıma böl" önerilir.

## Günüm

Sağ üstteki ayar düğmesindedir.

- Sabah, öğle, ikindi, akşam gibi vakitlerin saati değiştirilebilir. Değişiklik önceden kurulmuş alarmları oynatmaz.
- "Uyanış 8.30", "spor 18.00" gibi kendi vakitlerin eklenir. "Uyanış" eklenince "kalkınca", "uyandıktan 10 dk sonra" da anlaşılır.
- Süre söylenmezse "önce" ve "sonra" 30 dakikadır.

## Ezan, iftar, sahur

Sözler anlaşılır, saat sorulur: "“iftarda” saat kaçta?". Önerilen üç saat günün mevsimine göre ülkenin doğusu, ortası ve batısı için hesaplanır. Seçilen saat Günüm'e eklenirse bir daha sorulmaz; vakit günden güne kaydığı için oradan güncellenir.

## Temalar

Ayarlardan seçilir: Sage, Paper, Chrono, Spark. Açık ya da koyu hali telefonun ayarına uyar. Renkler `ui/Look.kt` içindedir; pencere, widget ve bildirimin kullandıkları `res/values/themes.xml` içinde yinelenir.

## Sekmeler ve Arşiv

- Üstteki çubukta Tümü, alarmlar, yapılacaklar ve fikirler vardır. Seçili sekmenin adı yazar, ötekiler simge ve sayıyla durur. Yanındaki kutu düğmesi Arşiv'i açar.
- Soldaki yuvarlağa basılan ya da sağa kaydırılan not Arşiv'e gider ve bitirildiği günün altında durur. Kurulu alarmı kapanır.
- Arşiv ayrı bir ekrandır: notlar gün gün kartlarda durur, aynı çubuk bu kez arşivi süzer. Satırın sağındaki düğme ya da sağa kaydırmak notu geri getirir; saati geçmemiş alarm yeniden kurulur.
- Çöp kutusu yalnızca görünen türü siler ve önce sorar.
- Tekrarlı alarm kaydırarak bitmez; nota dokunup "Tekrarı bitir"e basılır.
- Tümü'nde arama yapılınca arşivdekiler de çıkar.

## Notu düzenleme

- Nota ya da yanındaki üç noktaya dokununca alttan bir sekme açılır: yazı, saat, gün, tekrar, tekrarın bitiş günü, "Yalnızca bildirim", gece ayarı ve "Fikirlere taşı". "Tamam" yalnızca kapatır; notu bitirmek soldaki yuvarlaktadır.
- Değişiklikler hemen uygulanır. Sekme kapanınca altta altı saniye "Geri al" durur.
- "Aralıkla" seçilince saat ve dakika tekerlekten ayarlanır; en kısa aralık 5 dakikadır.
- Notu sola kaydırmak siler, sağa kaydırmak arşivler; ikisi de geri alınabilir.

## Alarm

- İlk açılışta gereken izinleri sırayla ister; ekran sonradan sağ üstteki ayar düğmesinden açılır.
- Kilit ekranında tam ekran açılır. Ses kısık başlayıp dokuz saniyede açılır.
- **Durdur** sesi keser, not açık kalır. **Bitti** notu da tamamlar. Tekrarlı alarmda ikisi de yalnızca o seferi kapatır.
- 5 dk, 30 dk, 1 saat ya da akşama/yarın sabaha ertelenir.
- Tekrarlı alarmı bitirmek için nota dokunup "Tekrarı bitir"e bas.
- Aynı anda gelen alarmlar tek ekranda toplanır, birlikte susar ya da ertelenir.
- On dakika susturulmazsa durur ve "Kaçırılan alarm" bildirimi kalır. Telefon kapalıyken geçen alarmlar da böyle bildirilir.
- Telefon yeniden başlayınca, kilit açılmadan da çalar.
- Ayarlar > Uygulamalar > "Zorla durdur" bütün alarmları keser; uygulama bir kez açılınca yeniden kurulurlar.

## Kod

| Klasör | İçerik |
|---|---|
| `core` | Cümle çözücü ve kurallar; Android'e bağlı değil, birim testleri var |
| `data` | Notların kaydı |
| `mind` | Uzun notu okuyan dil modeli; ağırlıkları `assets/model.bin` |
| `alarm` | Alarm kurma, çalma, bildirimler |
| `ui` | Görünüm parçaları |
| `widget` | Ana ekran widget'ı |
| `ci` | Emülatörde arayüz turu; Actions sekmesinden elle başlatılır |

Notlar Android'in kendi yedeğine dahildir; istenmezse `AndroidManifest.xml` içinde `allowBackup` `false` yapılır.

`app/sideload.keystore` repoyu gören herkese açık bir imza anahtarıdır; yalnızca güncellemenin eskisinin üstüne kurulabilmesi içindir.

## Lisanslar

Dil modeli ytu-ce-cosmos/turkish-mini-bert-uncased üzerine eğitildi (`licenses/Turkish-Mini-BERT-MIT.txt`). Yazı tipi Manrope (`licenses/Manrope-OFL.txt`), simgeler Material Symbols (`licenses/Material-Symbols-Apache-2.0.txt`).
