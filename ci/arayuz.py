"""Yayınlanacak APK'yı emülatöre kurup bir kullanıcı gibi gezer, her adımda ekran görüntüsü alır."""
import base64, io, re, shlex, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image

APK = sys.argv[1]
PKG = "com.yuererg.cabuknot"
MAIN = f"{PKG}/.MainActivity"
problems = []


def adb(*a, binary=False, timeout=120):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(cmd, **k):
    return adb("shell", cmd, **k)


def nodes():
    for _ in range(5):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        t = sh("cat /sdcard/ui.xml")
        if t.startswith("<?xml"):
            return [n.attrib for n in ET.fromstring(t).iter("node")]
        time.sleep(1)
    return []


def find(p, seconds=12):
    end = time.time() + seconds
    while True:
        for n in nodes():
            if re.search(p, n.get("text", "")) or re.search(p, n.get("content-desc", "")):
                x0, y0, x1, y1 = map(int, re.findall(r"\d+", n["bounds"]))
                return (x0 + x1) // 2, (y0 + y1) // 2
        if time.time() > end:
            return None


def seen():
    return [n.get("text") or n.get("content-desc") for n in nodes() if n.get("text") or n.get("content-desc")]


def expect(name, ok):
    print("TAMAM" if ok else "HATA ", name, flush=True)
    if not ok:
        problems.append(name)
        print("   görünen:", seen())
        shot("hata")


def tap(p, seconds=12):
    at = find(p, seconds)
    expect(f"dokun: {p}", bool(at))
    if at:
        sh(f"input tap {at[0]} {at[1]}")
        time.sleep(1.2)


def shot(name):
    im = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binary=True))).convert("RGB")
    im.thumbnail((420, 940))
    b = io.BytesIO()
    im.save(b, "JPEG", quality=62)
    print(f"@@{name} {base64.b64encode(b.getvalue()).decode()}", flush=True)


def share(text):
    sh(f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT {shlex.quote(text)} -n {MAIN}")
    time.sleep(1.5)


def add(text):
    share(text)
    tap("^Ekle$")


def alarms():
    return sh("dumpsys alarm").count(f"{PKG}.CAL")


def locked_ring(name):
    sh("input keyevent 223")
    ok = find("^Durdur$", 25)
    expect(f"{name}: kilit ekranında alarm açıldı", bool(ok))
    shot(name)


sh("settings put system time_12_24 24; settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
sh("cmd alarm set-timezone Europe/Istanbul; setprop persist.sys.timezone Europe/Istanbul")
print(adb("install", "-r", APK))
api = int(sh("getprop ro.build.version.sdk").strip())
if api >= 33:
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
sh(f"am start -W -n {MAIN}")
expect("ilk açılış", bool(find("Alarm yok")))
shot("01-bos")
share("her gün 9.00 ve 21.00 ilaç")
expect("önizleme iki saat", bool(find("Alarm her gün 09:00, 21:00")))
shot("02-onizleme")
tap("^Ekle$")
for t in ["yarın 14.30 dişçi", "hafta içi 7.30 kalk", "ekmek al", "fikir balkona sebzelik", "ekmek 12.50 tl"]:
    add(t)
sh("input keyevent 111")
time.sleep(1)
expect("iki ilaç alarmı", sum(n.get("text") == "ilaç" for n in nodes()) >= 2)
shot("03-liste")
tap(r"^Fikir \d")
expect("fikir sekmesi", bool(find("balkona sebzelik")))
tap("^Tümü")
tap("^Notlarda ara$")
sh("input text EKMEK")
time.sleep(1)
expect("arama", bool(find("ekmek al")))
shot("04-arama")
tap("Aramayı kapat")
tap("^kalk$")
expect("not sekmesi", bool(find("^Tamam$")))
shot("05-sekme")
tap("(?i)^cumartesi$")
shot("06-tekrar")
sh("input keyevent BACK")
expect("tekrar değişti", bool(find("Her pazartesi.*cumartesi")))
tap("Düzenle: ekmek 12.50 tl")
tap("^Sil$")
expect("silindi", bool(find("Not silindi")))
tap("Geri al")
expect("geri geldi", bool(find("^ekmek 12.50 tl$")))

# Fikir sekmesinde aynı kutuya yazılır; uzun notun başlığını model bulur
sh(f"am start -n {MAIN}")
time.sleep(1)
sh("input keyevent 111")
tap(r"^Fikir \d")
expect("uzun not düğmesi yok", not find("Uzun not yaz|Yeni fikir yaz", 1))
tap("^Aklına gelen fikir$")
sh("input text 'terasa%ssalincak'")
expect("fikir önizlemesi", bool(find("^Fikirlere eklenecek$")))
shot("16-fikir-kutusu")
tap("^Ekle$")
sh("input keyevent 111")
expect("fikir sekmesinde kaldı", bool(find("(?i)^terasa salincak$")) and bool(find("^Fikirler$")))
LONG = ("Dün akşam yürürken aklıma geldi, mahalledeki boş arsaya ortak sebze bahçesi kuralım. "
        "Herkes bir bölümle ilgilenir, ürün paylaşılır, sulama için yağmur deposu koyarız. Tohumları belediyeden isteriz.")
share(LONG)
time.sleep(4)
sh("input keyevent 111")
shot("17-uzun-not")
if not find("^Fikirler$|Sıradaki alarm|Çabuk Not", 2):
    sh("input keyevent BACK")
tap("^Tümü")
time.sleep(3)
titles = [s for s in seen() if s.lower() in LONG.lower() and 1 < len(s.split()) <= 6]
print("   başlık:", titles)
expect("başlığı model buldu", bool(titles))
shot("18-uzun-not-basligi")

add("6 saniye sonra birinci")
add("4 saniye sonra ikinci")
locked_ring("07-kilitte-alarm")
time.sleep(4)
expect("çakışan alarmlar birlikte", bool(find("^birinci$")) and bool(find("^ikinci$")))
expect("alarm sesi çalıyor", "USAGE_ALARM" in sh("dumpsys audio | grep -i 'state:started'"))
shot("08-iki-alarm")
tap("^30 dk$")
time.sleep(1)
expect("ses sustu", "USAGE_ALARM" not in sh("dumpsys audio | grep -i 'state:started'"))
sh("input keyevent 224; wm dismiss-keyguard; input keyevent 82")
sh(f"am start -n {MAIN}")
time.sleep(1)
expect("ertelendi", sum("Ertelendi" in (n.get("text") or "") for n in nodes()) == 2)
shot("09-ertelendi")

add("4 saniye sonra bitecek")
locked_ring("10-bitti")
tap("^Bitti$")
sh("input keyevent 224; wm dismiss-keyguard; input keyevent 82")
sh(f"am start -n {MAIN}")
time.sleep(1)

now = sh("date +%H:%M").strip()
h, m = map(int, now.split(":"))
t = (h * 60 + m + 2) % 1440
add(f"her gün {t // 60:02d}.{t % 60:02d} tekrar deneme")
sh("input keyevent 223")
ok = find("^Durdur$", 150)
expect("tekrarlı alarm çaldı", bool(ok))
tap("^Durdur$")
sh("input keyevent 224; wm dismiss-keyguard; input keyevent 82")
sh(f"am start -n {MAIN}")
time.sleep(1)
tap(r"^Alarm \d")
for _ in range(4):
    if find("Her gün, sıradaki yarın %02d:%02d" % (t // 60, t % 60), 2):
        break
    sh("input swipe 500 1500 500 800")
expect("yarına kuruldu", bool(find("Her gün, sıradaki yarın %02d:%02d" % (t // 60, t % 60), 2)))
shot("11-tekrar-yarina")

# Bildirim çubuğundan durdurma: ekran açık ve başka uygulamadayken
sh("input keyevent 111")
add("8 saniye sonra bildirimden")
sh("input keyevent 3")
time.sleep(11)
shot("12-acikken-alarm")
sh("cmd statusbar expand-notifications")
time.sleep(1)
tap("(?i)^durdur$")
sh("cmd statusbar collapse")
expect("bildirimden sustu", "USAGE_ALARM" not in sh("dumpsys audio | grep -i 'state:started'"))

sh("cmd uimode night yes")
sh(f"am start -n {MAIN}")
time.sleep(3)
shot("13-koyu")
sh("cmd uimode night no")

expect("alarm kurulu", alarms() > 0)
adb("reboot")
time.sleep(20)
adb("wait-for-device", timeout=300)
for _ in range(80):
    if sh("getprop sys.boot_completed").strip() == "1":
        break
    time.sleep(3)
time.sleep(25)
expect("yeniden başlatınca alarm kuruldu", alarms() > 0)
crash = adb("logcat", "-d", "-b", "crash")
expect("çökme yok", PKG not in crash)
print(crash[-3000:] if PKG in crash else "")
print("SORUNLAR:", problems)
sys.exit(1 if problems else 0)
