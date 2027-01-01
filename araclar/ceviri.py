#!/usr/bin/env python3
"""Arayüz çevirilerini denetler: python3 araclar/ceviri.py

- 20 dilin yazilar.xml dosyasında anahtarlar, biçim değişkenleri (%1$s gibi) ve çoğul biçimleri tam mı,
  arayuz_dili kendi etiketi mi, kaçırılmamış kesme ya da tırnak var mı?
- Kısıtlı ayar adımı, dönünce ekranda olan düğmeleri kendi adlarıyla mı söylüyor?
- res/xml/diller.xml bu dilleri mi sayıyor?
- Kotlin ve XML dosyalarında koda gömülü, kullanıcının göreceği metin kaldı mı?
Yalnızca standart kitaplığı kullanır.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ANA = Path(__file__).resolve().parent.parent / "app/src/main"
AD = "{http://schemas.android.com/apk/res/android}"
# Kaynak klasörü eki -> dil etiketi. Android Endonezceyi eski koduyla (in) arar; zh, Basitleştirilmiş Çincedir.
DILLER = {"": "en", "in": "id", "zh": "zh-Hans"} | {k: k for k in "tr de fr es pt it ru uk ar fa hi ja ko pl nl vi az".split()}
# Dilin kullandığı çoğul biçimleri (Unicode CLDR); yazılmayanlar one ve other kullanır.
COGUL = {"ar": "zero one two few many other", "ru": "one few many other", "uk": "one few many other", "pl": "one few many other",
         "fr": "one many other", "es": "one many other", "pt": "one many other", "it": "one many other",
         "id": "other", "ja": "other", "ko": "other", "zh-Hans": "other", "vi": "other"}
BICIM = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]")
TIRNAK = re.compile(r"[“„«‘「\"]\s*(.+?)\s*[”“»’」\"]")
hatalar = []


def hata(yer, ne):
    hatalar.append(f"{yer}: {ne}")


def metinler(f):
    """{anahtar: metin}; çoğullar 'ad/biçim' olur. Çevrilmeyenler alınmaz."""
    d = {}
    for e in ET.parse(f).getroot():
        if e.get("translatable") == "false":
            hata(f.parent.name, f"{e.get('name')}: yazilar.xml'deki her metin çevrilir")
        for ad, x in [(e.get("name"), e)] if e.tag == "string" else [(f"{e.get('name')}/{i.get('quantity')}", i) for i in e]:
            if ad in d:
                hata(f.parent.name, f"{ad}: iki kez var")
            d[ad] = "".join(x.itertext())
    return d


def ceviriler():
    dosyalar = {f.parent.name[7:]: f for f in ANA.glob("res/values*/yazilar.xml")}
    for ek in dosyalar.keys() ^ DILLER.keys():
        hata(f"values-{ek}", "çeviri yok" if ek in DILLER else "beklenmeyen dil")
    asil = metinler(dosyalar[""])
    tekil = {k for k in asil if "/" not in k}
    cogul = {k.split("/")[0] for k in asil if "/" in k}
    for ek, dil in DILLER.items():
        if ek not in dosyalar:
            continue
        yer, m = dosyalar[ek].parent.name, metinler(dosyalar[ek])
        beklenen = tekil | {f"{c}/{b}" for c in cogul for b in COGUL.get(dil, "one other").split()}
        for k in sorted(beklenen - m.keys()):
            hata(yer, f"{k}: eksik")
        for k in sorted(m.keys() - beklenen):
            hata(yer, f"{k}: fazla")
        for k in sorted(beklenen & m.keys()):
            a, s = asil[k if k in asil else k.split("/")[0] + "/other"], m[k]
            if sorted(BICIM.findall(a)) != sorted(BICIM.findall(s)):
                hata(yer, f"{k}: biçim değişkenleri farklı: {s}")
            if not s.strip() or s != s.strip():
                hata(yer, f"{k}: boş ya da kenarında boşluk var")
            if re.search(r"(?<!\\)['\"]", s) or s[0] in "@?":
                hata(yer, f"{k}: kaçırılmamış işaret: {s}")
        if m.get("arayuz_dili") != dil:
            hata(yer, f"arayuz_dili {m.get('arayuz_dili')}, {dil} olmalı")
        # Ayarlardan dönen kullanıcı ana ekranı görür: önce balon_kur'a, açılan pencerede uygulama_bilgisi'ne (%1$s) basar.
        # Tırnaktaki ilk ve son ad Android'in uyarısı ile menüsüdür.
        adlar = TIRNAK.findall(m.get("balon_ac_kisitli", "").replace("\\", ""))
        dugmeler = [m.get("balon_kur", "").replace("\\", ""), "%1$s"]
        if len(adlar) != 4 or adlar[1:3] != dugmeler:
            hata(yer, f"balon_ac_kisitli: düğmeler {dugmeler} olmalı, tırnaktakiler {adlar}")
        if m.get("hakkinda") == m.get("uygulama_bilgisi"):
            hata(yer, f"hakkinda ve uygulama_bilgisi aynı: {m.get('hakkinda')}")
    liste = ANA / "res/xml/diller.xml"
    sayilan = [e.get(AD + "name") for e in ET.parse(liste).getroot()] if liste.exists() else []
    if sorted(sayilan) != sorted(DILLER.values()):
        hata("diller.xml", f"dil listesi farklı: {sorted(set(sayilan) ^ set(DILLER.values()))}")


# Günlük yazıları, dillerin kendi adları (bilerek hep aynıdır) ve aramada harf eşlemesi.
MUAF = re.compile(r'Log\.[a-z]\(|@Deprecated|^\s*"[\w-]+" -> "[^"]+"$|^\s*private val BENZER')
# Metin gösteren yerlere doğrudan yazılmış dizge.
GOSTEREN = re.compile(r'(?:\b(?:text|hint|title|contentDescription)\s*=\s*|set(?:Title|Message|Items|\w+Button)\(|makeText\([^"]*,\s*|\b(?:dugme|yazi|bekle|gec|bildir)\([^"]*|SesHatasi\()"[^"]')


def koddaki_metinler():
    for f in sorted(ANA.glob("java/**/*.kt")):
        if f.name == "Paketler.kt":
            continue  # yalnızca dil kodları ve özetler
        # Açıklamalar silinir; dizgelerin içindeki "*/*" ve "https://" onları başlatmaz.
        kod = re.sub(r'"(?:[^"\\\n]|\\.)*"|//[^\n]*|/\*.*?\*/', lambda m: m[0] if m[0][0] == '"' else "\n" * m[0].count("\n"), f.read_text(), flags=re.S)
        for no, satir in enumerate(kod.split("\n"), 1):
            if MUAF.search(satir):
                continue
            for s in re.findall(r'"((?:[^"\\]|\\.)*)"', satir):
                # İçerdeki ${...} koddur. Kalan: ASCII dışı harf, iki sözcük ya da büyük harfle başlayan sözcük.
                s = re.sub(r"\$\{[^}]*\}|\$\w+|\\u[0-9a-fA-F]{4}|\\.", " ", s)
                if s not in ("no-Bokmål", "Hant", "Cyrl", "Latn") and re.search(r"[^\W\d_a-zA-Z]|[a-zA-Z]{2,} +[a-zA-Z]{2,}|^\s*[A-Z][a-z]+\s*$", s):
                    hata(f"{f.name}:{no}", f"koda gömülü metin: {s.strip()}")
                    break
            else:
                if GOSTEREN.search(satir):
                    hata(f"{f.name}:{no}", f"koda gömülü metin: {satir.strip()}")
    for f in [ANA / "AndroidManifest.xml", *ANA.glob("res/xml/*.xml")]:
        for e in ET.parse(f).iter():
            for k in ("label", "description", "summary", "title"):
                v = e.get(AD + k)
                if v and not v.startswith("@string/"):
                    hata(f.name, f"koda gömülü metin: {v}")


ceviriler()
koddaki_metinler()
for h in hatalar:
    print("::error::" + h)
print(f"{len(DILLER)} dil denetlendi, {len(hatalar)} sorun")
sys.exit(bool(hatalar))
