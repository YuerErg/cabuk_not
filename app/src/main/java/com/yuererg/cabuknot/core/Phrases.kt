package com.yuererg.cabuknot.core

/** Saat yerine kullanılan sözler: "grup:dakika farkı:söz,söz". Sadeleştirilmiş yazımdadır. Süreli olanlar ("uyandıktan 10 dk sonra") [Moments]'ta türetilir. */
internal object Phrases {
    val LIST = listOf(
        "UYANMA:0:" +
            "uyaninca,uyanir uyanmaz,gozumu acar acmaz,gozumu acinca,kalkinca,kalkar kalkmaz,yataktan kalkinca," +
            "yataktan cikinca,sabah uyaninca,sabah kalkinca,sabah gozumu acinca,uyandigimda,kalktigimda,ilk uyandigimda," +
            "ayilinca,ayilir ayilmaz,uyanip kalkinca,uyanir uyanmz,kalkar kalkmz,uyandigim zaman,kalktigim zaman",
        "UYANMA:-30:" +
            "uyanmadan once,kalkmadan once",
        "UYANMA:30:" +
            "uyandiktan sonra,kalktiktan sonra,uyanma sonrasi,uyandktan sonra",
        "KAHVALTI:0:" +
            "kahvaltida,kahvalti vakti,kahvalti saati,kahvalti zamani,kahvalti yaparken,kahvalti ederken," +
            "kahvaltiya oturunca,kahvalti masasinda,kahvalti masasina oturunca,sabah kahvaltisinda,kahvalti bitince," +
            "kahvalti biter bitmez,kahvaltidan kalkinca,kahvalti yaparkn",
        "KAHVALTI:-30:" +
            "kahvalti oncesi,kahvaltidan once,kahvaltidan evvel,kahvalti yapmadan once,sabah kahvaltisindan once," +
            "kahvaltidan onc",
        "KAHVALTI:30:" +
            "kahvalti sonrasi,kahvaltidan sonra,kahvalti yaptiktan sonra,sabah kahvaltisindan sonra,kahvaltidan snra",
        "ISE_GIDIS:0:" +
            "ise giderken,ise gidince,ise varinca,ise varir varmaz,ise girince,isyerine varinca,is yerine gidince," +
            "ofise giderken,ofise gecince,ofise varinca,ofise girince,ofise gelir gelmez,mesai baslarken,mesai basinda," +
            "mesai baslangicinda,isbasi yapinca,is basi yaparken,dukkani acinca,dukkani acarken,dukkana gidince," +
            "vardiya basinda,nobet basinda,ise gderken",
        "ISE_GIDIS:-30:" +
            "ise cikmadan once,ise gitmeden once,mesaiye baslamadan once,ofise gecmeden once,ise gitmedn once",
        "ISE_GIDIS:30:" +
            "mesai basladiktan sonra",
        "OGLE_ARASI:0:" +
            "ogle arasinda,oglen arasinda,ogle molasinda,oglen molasinda,ogle tatilinde,oglen tatilinde,ogle yemeginde," +
            "oglen yemeginde,ogle yemegi vakti,oglen yemegi saati,ogle arasina cikinca,ogle molasina cikinca," +
            "ogle yemegine cikarken,ogle teneffusunde,oglen teneffusunde,yemek arasinda,yemek molasinda,ogle arasi bitince," +
            "ogle arasnda,yemek molasnda",
        "OGLE_ARASI:-30:" +
            "ogle arasindan once,ogle molasindan once,ogle yemeginden once,oglen yemeginden once,ogle arasi bitmeden once",
        "OGLE_ARASI:30:" +
            "ogle arasindan sonra,ogle molasindan sonra,ogle yemeginden sonra,oglen yemeginden sonra,ogle yemegi sonrasi",
        "IS_CIKISI:0:" +
            "is cikisi,is cikisinda,isten cikinca,isten cikarken,isten cikar cikmaz,isten sonra,paydosta,paydos edince," +
            "paydos olunca,mesai bitince,mesai bitiminde,mesai sonunda,mesaiden sonra,mesaiden cikinca,ofisten cikinca," +
            "ofisten cikarken,ofis cikisi,isyerinden cikinca,is yerinden cikarken,dukkani kapatinca,dukkani kapatirken," +
            "kepenk indirince,santiyeden cikinca,nobet cikisi,nobetten cikinca,vardiya cikisi,vardiya bitince,is ckisi," +
            "mesai bitnce,isten ckinca,is sonrasi,mesai sonrasi",
        "IS_CIKISI:-30:" +
            "isten cikmadan once,mesai bitmeden once,ofisten cikmadan once,paydostan once",
        "IS_CIKISI:30:" +
            "isten ciktiktan sonra,is cikisi sonrasi",
        "OKUL_CIKISI:0:" +
            "okul cikisi,okul cikisinda,okuldan cikinca,okuldan cikarken,okuldan cikar cikmaz,okuldan sonra,okul bitince," +
            "okul bitiminde,okul dagilinca,okul dagilirken,ders bitince,dersler bitince,dersten cikinca,dersten sonra," +
            "ders cikisi,son ders bitince,son dersten cikinca,son zil calinca,cikis zilinde,kampusten cikinca," +
            "fakulteden cikinca,siniftan cikinca,kurstan cikinca,dershaneden cikinca,okul ckisi,okul bitnce,dersten snra," +
            "okul sonrasi",
        "OKUL_CIKISI:-30:" +
            "okuldan cikmadan once,okul bitmeden once,ders bitmeden once",
        "OKUL_CIKISI:30:" +
            "okul cikisi sonrasi,okuldan ciktiktan sonra",
        "EVE_VARIS:0:" +
            "eve varinca,eve gelince,eve girince,eve gecince,eve donunce,eve ulasinca,eve vardigimda,eve geldigimde," +
            "eve girdigimde,eve dondugumde,eve varir varmaz,eve gelir gelmez,eve girer girmez,eve adim atinca," +
            "eve adim atar atmaz,eve donerken,eve giderken,eve gecerken,eve yaklasirken,yurda donunce,yurda varinca," +
            "eve grince,eve gderken",
        "EVE_VARIS:-30:" +
            "eve varmadan once,eve gelmeden once,eve donmeden once,eve girmeden once,eve varmadn once",
        "EVE_VARIS:30:" +
            "eve geldikten sonra,eve vardiktan sonra,eve girdikten sonra",
        "AKSAM_YEMEGI:0:" +
            "aksam yemeginde,aksam yemegi vakti,aksam yemegi saati,aksam yemegi zamani,aksam sofrasinda," +
            "aksam sofraya oturunca,aksam yemegine oturunca,aksam yemegini yerken,aksam yemegi hazirlarken," +
            "aksam yemegi bitince,aksam yemegi biter bitmez,aksam yemeginden kalkinca,aksam yemegini bitirince," +
            "aksam ymeginde",
        "AKSAM_YEMEGI:-30:" +
            "aksam yemegi oncesi,aksam yemeginden once,aksam yemeginden evvel,aksam yemegine oturmadan once," +
            "aksam yemegine baslamadan once,aksam yemegnden once",
        "AKSAM_YEMEGI:30:" +
            "aksam yemegi sonrasi,aksam yemeginden sonra,aksam yemegini yedikten sonra,aksam yemegnden sonra",
        "YATMA:-30:" +
            "yatmadan once,uyumadan once,uykudan once,uykuya gecmeden once,uykuya dalmadan once,yataga girmeden once," +
            "gece yatmadan once,gece uyumadan once,basimi yastiga koymadan once,yatmadn once,uyumadn once,yatmadan evvel," +
            "uyumadan evvel",
        "YATMA:0:" +
            "yatarken,tam yatarken,gece yatarken,yataga girince,yataga girerken,yataga gecince,yataga yatinca," +
            "yataga uzaninca,yatma vakti,yatma zamani,uyku vakti,uyku zamani,uyku saati,yatacagim zaman," +
            "yastiga basimi koyunca",
        "YEMEK:30:" +
            "yemekten sonra,yemek sonrasi,yemek yedikten sonra,tok karnina,yemekten snra",
        "YEMEK:-30:" +
            "yemekten once,yemek oncesi,yemekten evvel,yemek yemeden once,ac karnina",
        "YEMEK:0:" +
            "yemekte,yemek yerken,yemek vakti,yemek saati,yemek zamani,yemek esnasinda,yemek sirasinda,sofradayken," +
            "sofradan kalkinca,yemek bitince,yemek biter bitmez,yemegi bitirince,yemekten kalkinca,yemek yerkne",
    )
}
