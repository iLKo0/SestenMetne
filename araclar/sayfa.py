#!/usr/bin/env python3
"""README'leri, docs/ sayfalarını ve mağaza metinlerini denetler: python3 araclar/sayfa.py [--dis]

- Göreli bağlantı, görsel ve sayfa içi hedeflerin hepsi var mı? docs/gorsel'de kullanılmayan dosya kaldı mı?
- Her sayfa öteki dildeki eşine bağlanıyor mu, lang ve hreflang doğru mu?
- Gizlilik sayfaları uygulamadaki metinle paragraf paragraf aynı mı?
- Dil sayısı ve listesi Paketler.kt ile tutuyor mu?
- fastlane metinleri F-Droid sınırlarına uyuyor mu, bu sürümün değişiklik notu var mı?
- --dis: dış bağlantılar 200 dönüyor mu? (ağ ister, CI'da çalışmaz)
Yalnızca standart kitaplığı kullanır.
"""
import re
import sys
import urllib.request
from html.parser import HTMLParser
from pathlib import Path

KOK = Path(__file__).resolve().parent.parent
SITE = "https://ilko0.github.io/SestenMetne/"
DEPO = "https://github.com/iLKo0/SestenMetne"
# (sayfa, dili, öteki dildeki eşi)
SAYFALAR = [("README.md", "en", "README.tr.md"), ("README.tr.md", "tr", "README.md"),
            ("docs/index.html", "en", "docs/tr/index.html"), ("docs/tr/index.html", "tr", "docs/index.html"),
            ("docs/privacy.html", "en", "docs/tr/gizlilik.html"), ("docs/tr/gizlilik.html", "tr", "docs/privacy.html"),
            ("docs/gizlilik.html", "tr", "docs/privacy.html")]
hatalar = []


def hata(yer, ne):
    hatalar.append(f"{yer}: {ne}")


class Oku(HTMLParser):
    """Bağlantılar, kimlikler, hreflang'lar ve <main> içindeki paragraflar."""
    def __init__(self, metin):
        super().__init__()
        self.bag, self.kimlik, self.dil, self.esler, self.yenile, self.p, self.ac = [], set(), None, {}, None, [], False
        self.feed(metin)

    def handle_starttag(self, tag, a):
        a = dict(a)
        self.bag += [a[k] for k in ("href", "src") if a.get(k)]
        self.kimlik |= {a["id"]} if a.get("id") else set()
        if tag == "html": self.dil = a.get("lang")
        if tag == "link" and a.get("rel") == "alternate": self.esler[a["hreflang"]] = a["href"]
        if tag == "meta" and a.get("property") in ("og:image", "og:url"): self.bag.append(a["content"])
        if tag == "meta" and a.get("http-equiv") == "refresh":
            self.yenile = a["content"].split("url=")[1]
            self.bag.append(self.yenile)
        if tag in ("h1", "h2", "p"): self.p.append(""); self.ac = True

    def handle_endtag(self, tag):
        if tag in ("h1", "h2", "p"): self.ac = False

    def handle_data(self, d):
        if self.ac: self.p[-1] += d


def dosya(yol):
    """Bağlantının gösterdiği dosya; klasör bağlantısı index.html'dir."""
    return yol / "index.html" if yol.is_dir() and "docs" in yol.parts else yol


def adres(s):
    """Yayımlanacak sayfanın adresi."""
    return SITE + s.removeprefix("docs/").removesuffix("index.html")


def capalar(f, s):
    if f.suffix == ".html": return Oku(s).kimlik
    return {re.sub(r"[^\w\- ]", "", b.lower()).replace(" ", "-") for b in re.findall(r"^#+ (.+)$", s, re.M)}


dis, gorulen = set(), set()
bilinen = {(KOK / s).resolve() for s, _, _ in SAYFALAR}
for f in [*KOK.glob("README*"), *(KOK / "docs").rglob("*.html")]:
    if f.resolve() not in bilinen: hata(f.relative_to(KOK), "SAYFALAR listesinde yok")
sayi = len({re.split("[-_]", k)[0] for l in re.findall(r"listOf\(([^)]*)\), \d", (KOK / "app/src/main/java/tr/sestenmetne/Paketler.kt").read_text("utf-8"))
            for k in re.findall(r'"([^"]+)"', l)})
for s, dil, es in SAYFALAR:
    f = KOK / s
    m = f.read_text("utf-8")
    o = Oku(m)
    baglar = o.bag + (re.findall(r"\]\(([^)\s]+)\)", m) if f.suffix == ".md" else [])
    hedefler = set()
    for b in baglar:
        # Yayındaki adresler dalda karşılık gelen dosyayla denetlenir.
        if b.startswith(SITE): yol = KOK / "docs" / b[len(SITE):]
        elif b.startswith(f"{DEPO}/blob/main/"): yol = KOK / b[len(f"{DEPO}/blob/main/"):]
        elif b.startswith(f"{DEPO}#"): yol = KOK / ("README.md" + b[len(DEPO):])
        elif re.match(r"https?:", b): dis.add(b); continue
        elif b.startswith("#"): yol = Path(f"{f}{b}")
        else: yol = f.parent / b
        ad, _, capa = str(yol).partition("#")
        h = dosya(Path(ad).resolve())
        if not h.exists(): hata(s, f"bağlantının hedefi yok: {b}"); continue
        gorulen.add(h)
        if not re.match("https?:", b): hedefler.add(h)
        if capa and capa not in capalar(h, h.read_text("utf-8")): hata(s, f"sayfada böyle bir bölüm yok: {b}")
    if (KOK / es).resolve() not in hedefler: hata(s, f"eşine bağlantı yok: {es}")
    if f.suffix == ".html" and o.dil != dil: hata(s, f"lang {o.dil}, {dil} olmalı")
    if f.suffix == ".html" and not o.yenile:
        en, tr = (s, es) if dil == "en" else (es, s)
        if o.esler != {"en": adres(en), "tr": adres(tr), "x-default": adres(en)}: hata(s, f"hreflang: {o.esler}")
    if "<!-- diller -->" in m:
        liste = re.search(r"<!-- diller -->(.*?)<!-- /diller -->", m)[1].split(", ")
        if len(set(liste)) != sayi: hata(s, f"{len(set(liste))} dil sayılıyor, Paketler.kt'de {sayi}")
    for n in re.findall(r"(\d+) (?:(?:speech |konuşma )?(?:languages|dil))", m):
        if int(n) not in (sayi, 20): hata(s, f"dil sayısı {n}, Paketler.kt'de {sayi}")
for g in (KOK / "docs/gorsel").iterdir():
    if g.resolve() not in gorulen: hata("docs/gorsel", f"kullanılmıyor: {g.name}")
if Oku((KOK / "docs/gizlilik.html").read_text("utf-8")).yenile != "tr/gizlilik.html": hata("docs/gizlilik.html", "tr/gizlilik.html'ye götürmüyor")

for s, a in (("docs/privacy.html", "gizlilik-en.txt"), ("docs/tr/gizlilik.html", "gizlilik.txt")):
    uygulama = [p for p in (KOK / "app/src/main/assets" / a).read_text("utf-8").splitlines() if p.strip()]
    sayfa = Oku((KOK / s).read_text("utf-8")).p
    # Son paragraf iletişimdir: uygulama metne adresi kendisi ekler, sayfada bağlantı olur.
    if sayfa[:-1] != uygulama:
        for x, y in zip(sayfa + [""] * len(uygulama), uygulama):
            if x != y: hata(s, f"{a} ile ayrılıyor:\n    sayfa:    {x[:120]}\n    uygulama: {y[:120]}"); break
        else: hata(s, f"{a} ile paragraf sayısı farklı")

kod = re.search(r"versionCode = (\d+)", (KOK / "app/build.gradle.kts").read_text())[1]
for d in sorted((KOK / "fastlane/metadata/android").iterdir()):
    for ad, sinir in (("title.txt", 50), ("short_description.txt", 80), ("full_description.txt", 4000), (f"changelogs/{kod}.txt", 500)):
        t = (d / ad).read_text("utf-8").strip() if (d / ad).exists() else ""
        if not 0 < len(t) <= sinir: hata(f"{d.name}/{ad}", f"{len(t)} karakter (en çok {sinir})")
        if ad.startswith("short") and t.endswith("."): hata(f"{d.name}/{ad}", "sonda nokta olmaz")
        print(f"{d.name}/{ad}: {len(t)}/{sinir}")
        for n in re.findall(r"(\d+) (?:speech languages|languages|dilde|konuşma dili)", t):
            if int(n) not in (sayi, 20): hata(f"{d.name}/{ad}", f"dil sayısı {n}")

if "--dis" in sys.argv:
    for u in sorted(dis):
        try:
            with urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"}), timeout=30) as r: k = r.status
        except Exception as e: k = getattr(e, "code", e)
        print(k, u)
        if k != 200: hata(u, str(k))

print(f"{len(SAYFALAR)} sayfa, {sayi} konuşma dili, {len(hatalar)} sorun")
if hatalar: sys.exit("\n".join(hatalar))
