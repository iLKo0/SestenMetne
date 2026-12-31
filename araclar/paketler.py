#!/usr/bin/env python3
"""tinyasr'ın sabit commit'indeki dil modellerinden Paketler.kt dosyasını üretir.

Modeller (yaklaşık 1,3 GB) tek tek akıtılır, diske yazılmaz; yalnızca başlıkları okunur ve özetleri alınır.
Kullanım: python3 araclar/paketler.py
"""
import hashlib
import json
import re
import struct
import sys
import urllib.request
import zlib
from pathlib import Path

DEPO = "dkaraush/tinyasr"
COMMIT = "c2e03f26442ab2e4b9e14c3919a85eede2f86d84"
ADRES = f"https://raw.githubusercontent.com/{DEPO}/{COMMIT}/models/"
ALINMAYAN = {"en-fa"}  # Farsça için daha doğru olan "fa" var.
SECILEN = {"en": "en-ru-uk"}  # Diğer ortak dillerde az dilli paket seçilir.
CIKTI = Path(__file__).resolve().parent.parent / "app/src/main/java/tr/sestenmetne/Paketler.kt"
PARCA = 1 << 16
BASLIK = 1 << 20  # Dil ayarları dosyanın başındadır; bu kadarı yeter.


def ac(adres):
    return urllib.request.urlopen(urllib.request.Request(adres, headers={"User-Agent": "paketler.py"}), timeout=60)


def diller(b):
    """TZF3-7 başlığındaki lang.0, lang.1... kodları (biçim: motor/tinyasr/src/model.rs, parse_cursor)."""
    yer = 4

    def sayi(bicim):
        nonlocal yer
        (v,) = struct.unpack_from(bicim, b, yer)
        yer += struct.calcsize(bicim)
        return v

    def yazi():
        nonlocal yer
        n = sayi("<H")
        if yer + n > len(b):
            raise ValueError("başlık beklenenden uzun")
        yer += n
        return b[yer - n:yer].decode()

    if b[:4] not in (b"TZF3", b"TZF4", b"TZF5", b"TZF6", b"TZF7"):
        raise ValueError(f"bilinmeyen model biçimi: {b[:4]!r}")
    tam = {}
    for _ in range(sayi("<I")):
        ad = yazi()
        tam[ad] = sayi("<i")
    metin = {}
    for _ in range(sayi("<I")):
        ad = yazi()
        metin[ad] = yazi()
    kodlar = []
    while kod := metin.get(f"lang.{len(kodlar)}"):
        if not re.fullmatch(r"[A-Za-z]{2,3}([-_]\w+)*", kod):
            raise ValueError(f"beklenmeyen dil kodu: {kod!r}")
        kodlar.append(kod)
    if not kodlar or len(kodlar) != len(set(kodlar)) or len(kodlar) != sum(bool(re.fullmatch(r"lang\.\d+", a)) for a in metin):
        raise ValueError(f"dil listesi bozuk: {kodlar}")
    return kodlar


def incele(ad, boyut, blob):
    """Dosyayı akıtır; (dil kodları, açılmış dosyanın SHA-256'sı) verir."""
    coz = zlib.decompressobj(wbits=31)
    sha, git, bas, inen = hashlib.sha256(), hashlib.sha1(b"blob %d\0" % boyut), bytearray(), 0
    with ac(ADRES + ad + ".tzf.gz") as g:
        while p := g.read(PARCA):
            inen += len(p)
            git.update(p)
            while p:
                acik = coz.decompress(p, 1 << 20)
                p = coz.unconsumed_tail
                sha.update(acik)
                bas += acik[:BASLIK - len(bas)]
    if inen != boyut or git.hexdigest() != blob:
        raise ValueError("inen dosya depodakiyle aynı değil")
    if not coz.eof or coz.unused_data:
        raise ValueError("gzip dosyası bozuk")
    return diller(bytes(bas)), sha.hexdigest()


def denetle(paketler):
    """Her dil tek bir pakete gitmeli; Paketler.dilIcin ile aynı kural."""
    for kod in sorted({k for p in paketler for k in p[1]}):
        adaylar = sorted((len(p[1]), p[0]) for p in paketler if kod in p[1])
        if kod in SECILEN:
            if SECILEN[kod] not in [a for _, a in adaylar]:
                raise ValueError(f"{kod}: {SECILEN[kod]} paketinde yok")
        elif len(adaylar) > 1 and adaylar[0][0] == adaylar[1][0]:
            raise ValueError(f"{kod}: hangi paketin seçileceği belirsiz: {adaylar}")
        if len(adaylar) > 1:
            print(f"ortak dil {kod}: {', '.join(a for _, a in adaylar)} -> {SECILEN.get(kod, adaylar[0][1])}", file=sys.stderr)


def kotlin(paketler):
    satirlar = "\n".join(
        f'        Paket("{ad}", listOf({", ".join(f"{chr(34)}{k}{chr(34)}" for k in kodlar)}), {boyut}, "{sha}"),'
        for ad, kodlar, boyut, sha in paketler)
    secilen = "".join(f'"{k}" -> "{a}"; ' for k, a in SECILEN.items())
    return f'''// araclar/paketler.py üretir; elle değiştirme.
package tr.sestenmetne

/** Bir dil paketi. [boyut] inen .gz dosyasının, [sha] açılmış .tzf dosyasınındır. */
class Paket(val ad: String, val diller: List<String>, val boyut: Long, val sha: String)

/** tinyasr'ın dil paketleri (commit {COMMIT[:7]}). */
object Paketler {{
    val hepsi: List<Paket> = listOf(
{satirlar}
    )

    /** Açılmış dosyanın SHA-256 özetinden (küçük harf) paketi bulur. */
    fun bul(sha: String): Paket? = hepsi.find {{ it.sha == sha }}

    /** Dilin önerilen paketi. Dil birkaç pakette varsa en az dilli olan seçilir; ayrıcalıklar elle belirlenir. */
    fun dilIcin(kod: String): Paket? {{
        val secilen = when (kod) {{ {secilen}else -> null }}
        return hepsi.filter {{ if (secilen != null) it.ad == secilen else kod in it.diller }}.minByOrNull {{ it.diller.size }}
    }}

    fun adres(p: Paket): String = "{ADRES}${{p.ad}}.tzf.gz"
}}
'''


def main():
    with ac(f"https://api.github.com/repos/{DEPO}/contents/models?ref={COMMIT}") as g:
        dosyalar = json.load(g)
    paketler = []
    for d in sorted(dosyalar, key=lambda d: d["name"]):
        ad = d["name"].removesuffix(".tzf.gz")
        if ad == d["name"] or ad in ALINMAYAN:
            continue
        if not re.fullmatch(r"[a-z]+(-[a-z]+)*", ad):
            raise ValueError(f"beklenmeyen dosya adı: {ad!r}")
        kodlar, sha = incele(ad, d["size"], d["sha"])
        paketler.append((ad, kodlar, d["size"], sha))
        print(ad, " ".join(kodlar), d["size"], sha, file=sys.stderr, flush=True)
    denetle(paketler)
    CIKTI.write_text(kotlin(paketler), encoding="utf-8", newline="\n")
    print(f"{len(paketler)} paket, {len({k for p in paketler for k in p[1]})} dil: {CIKTI.name}", file=sys.stderr)


if __name__ == "__main__":
    main()
