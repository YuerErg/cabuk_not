package com.yuererg.cabuknot.core

/** Notlarda iş bildiren fiiller (emir, sadeleştirilmiş yazım). Cümlede bunlardan biri varsa olumsuz ya da geçmiş söz alarmı engellemez. */
internal val TASK_VERBS: String = (
    "ac acikla actir affet agirla aksatma aktar al amacla ambalajla anla anlas anlat ara arastir arsivle artir as asila " +
    "asilat at atla ayarla aydinlat ayikla ayir ayirt ayril azalt bagisla bagla baglan baharatla bahset bak baktir bandajla " +
    "bantla baris barkodla basla baslat bastir bekle belgele belirle belirt besle bic bicimle bicimlendir bildir " +
    "birak birakma biriktir birlestir bitir bol bolustur bosalt boyat bozdur buda bugula buk bul bulus butcele buyut " +
    "cabala cagir cak calis calistir calkala capala carp cek cektir cercevelet cevapla cevir cigne cik cikar cikart cikarttir " +
    "cikma cilala ciltlet cirp civile ciz cogalt coz cozdur dagit dal damgala damlat danis daralt de degerlendir degistir del " +
    "demle dene denetle derle destekle devret dik diktir dile dilimle dinle dinlen dinlet diz dogra dogrul dok dokun dolas " +
    "doldur doldurt donat dondur dosyala doyur dur durdur durula dusun duyur duzelt duzenle egil egit ek ekle elestir emret " +
    "emzir ertele eslestir esne esnet et etiketle ettir ez ezberle faturala faturalandir feshet filtrele fircala firinla " +
    "formatla gec geciktirme gecir gel gelistir genislet gerek gerekiyor getir gevset gez gezdir gir git giy giydir gom " +
    "gonder gor goruntule gorus goster gotur gozetle gozle grupla gubrele guncelle haberles hallet harca hasla hatirla " +
    "hatirlat havalandir hazirla hazirlan hedefle helalles hesapla hizlandir ic ilacla ilet ilgilen imzala imzalat in incele " +
    "incelt indir isaretle isit islat ismarla iste istifle it iyilestir izle kacir kacirma kaldir kalk kapa kapat kapattir " +
    "kaplat karart kargola karistir karsila karsilastir katalogla katil katla kavanozla kavra kavur kaydet kaydettir kaydir " +
    "kaydol kaynat kazi kes kesfet kesinlestir keskinlestir kilitle kirala kirp kisalt kisirlastir kiyasla kizart kodla kokla " +
    "kolaylastir kolla konus kopurt kopyala kopyalat koru kos koy kozle kremle kucult kullan kur kurgula kurtar kurula kurut " +
    "kutla lazim lehimle listele mayala mesajlas muhurle naklet netlestir notla odaklan ode ogren ogret ogut oksa oku ol olc " +
    "olctur olustur onar onayla oner ongor op ort ortun otur ovala ozetle paketle parcala parlat paspasla paylas paylastir " +
    "percinle pisir planla pompala posetle postala programla puanla puskurt raporla reddet rendele sabitle sabret " +
    "sahiplen sakinlestir sakla salla sap sar saril sat say sec sergile serinlet serp sertlestir seslen seyret sifirla " +
    "sifrele sigortala sigortalat sik sikistir sil sildir sina siniflandir sirala sisir siva sogut sok sonlandir sor " +
    "sorgula sosla soyle soyun sozles sukret sula supur surdur surgule surukle susle suz tak taktir tamamla tani tanis tanit " +
    "tara tarat tartil tartis tasarla tasi tasin tat tazele tekrarla temizle terbiyele teyelle tikla tirman toparla topla tut " +
    "tuzla ufle ugra ugras ugurla ulas unutma uret utule uyan uyar uyu uyut uzaklastir uzan uzat uzlas vakumla var varsay " +
    "vazgec vedalas ver vernikle vidala vurgula yakala yakinlastir yalit yanitla yap yapistir yatir yavaslat yayinla " +
    "yaz yazdir yazis yedekle yenile yenilet yerles yerlestir yetis yika yikan yikat yogur yolla yonet yonlendir yor yukle " +
    "yukselt yumusat yuru yut yuz yuzles zimparala zipla"
).split(" ").joinToString("|")
