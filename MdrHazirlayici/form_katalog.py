"""Resmî ASME form PDF'lerindeki doldurulabilir alanların kataloğu.

ASME'nin yayımladığı formlardaki alan adları düzensizdir ("Text24", "undefined_2"...). Bu modül
her alanın anlamını sayfadaki yerleşimden çıkarır:
  * bolum  : alanın bulunduğu numaralı madde ("9. MAWP" -> 9)
  * etiket : alanın solundaki yazı (aynı satırda) - ör. "Manufactured by"
  * alt    : alanın altındaki küçük açıklama - ör. "(Internal)"
  * sutun  : tablo içindeyse sütun başlığı - ör. "Flange Thk"
  * satir  : tablo içindeyse satır sırası (1, 2, ...)
  * tablo  : tablo başlığı - ör. "Body Flanges on Shells"
Bu bilgilerle form_esleme.py her alanı proje verisine bağlar.
"""
from __future__ import annotations

import os
import re
from dataclasses import dataclass, field

import pymupdf

# Program içindeki form adı -> resmî ASME dosyası (2025 baskısıyla aynı revizyonlar)
FORMLAR = {
    "U-1": ("BPVC_VIII_1_U-1-2025.pdf", "Manufacturer's Data Report for Pressure Vessels"),
    "U-1A": ("BPVC_VIII_1_U-1A-2025.pdf", "Manufacturer's Data Report for Pressure Vessels (Alternative Form for Single-Chamber, Completely Shop- or Field-Fabricated Vessels Only)"),
    "U-1B": ("BPVC_VIII_1_U-1B-2021.pdf", "Manufacturer's Supplementary Data Report for Graphite Pressure Equipment"),
    "U-1P": ("BPVC_VIII_1_U-1P-2025.pdf", "Manufacturer's Data Report for Plate Heat Exchangers"),
    "U-2": ("BPVC_VIII_1_U-2-2025.pdf", "Manufacturer's Partial Data Report"),
    "U-2A": ("BPVC_VIII_1_U-2A-2025.pdf", "Manufacturer's Partial Data Report (Alternative Form)"),
    "U-3": ("BPVC_VIII_1_U-3-2021.pdf", "Manufacturer's Certificate of Compliance Covering Pressure Vessels to Be Stamped With the UM Designator"),
    "U-3A": ("BPVC_VIII_1_U-3A-2021.pdf", "Manufacturer's Certificate of Compliance Covering Pressure Vessels to Be Stamped With the UM Designator (Alternative Form for Single-Chamber, Completely Shop-Fabricated Vessels Only)"),
    "U-3P": ("BPVC_VIII_1_U-3P-2021.pdf", "Manufacturer's Certificate of Compliance Covering Plate Heat Exchangers to Be Stamped With the UM Designator"),
    "U-4": ("BPVC_VIII_1_U-4-2019.pdf", "Manufacturer's Data Report Supplementary Sheet"),
    "U-5": ("BPVC_VIII_1_U-5-2019.pdf", "Manufacturer's Data Report Supplementary Sheet - Shell-and-Tube Heat Exchangers"),
    "U-5B": ("BPVC_VIII_1_U-5B-2025.pdf", "Manufacturer's Supplementary Data Report for Graphite Shell-and-Tube Heat Exchangers"),
}


def kaynak_yolu(*parca) -> str:
    import sys
    taban = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(taban, *parca)


def form_yolu(form: str) -> str:
    return kaynak_yolu("sablonlar", "resmi", FORMLAR[form][0])


@dataclass
class Alan:
    ad: str
    sayfa: int
    rect: tuple
    punto: float
    bolum: int = 0
    bolum_metni: str = ""
    etiket: str = ""
    alt: str = ""
    sutun: str = ""
    ust_sutun: str = ""
    satir: int = 0
    tablo: str = ""
    satir_etiketi: str = ""   # tablo satırının solundaki "(a)", "(b)"
    blok: str = ""            # üstteki sertifika başlığı ("CERTIFICATE OF SHOP/FIELD INSPECTION")
    anahtar: str = ""         # form_esleme sonucunda
    madde: str = ""           # U-4'e taşmada kullanılacak madde ("Line 9")

    @property
    def aciklama(self) -> str:
        parcalar = []
        if self.blok:
            parcalar.append(self.blok)
        elif self.bolum:
            parcalar.append(f"{self.bolum}. {self.bolum_metni}".strip())
        if self.tablo:
            parcalar.append(self.tablo)
        if self.sutun:
            s = f"{self.ust_sutun} {self.sutun}".strip() if self.ust_sutun and self.ust_sutun not in self.sutun else self.sutun
            parcalar.append(s + (f" [{self.satir_etiketi or self.satir}]" if self.satir else ""))
        else:
            if self.etiket:
                parcalar.append(self.etiket)
            if self.alt:
                parcalar.append(self.alt)
        return " / ".join(p for p in parcalar if p) or self.ad


@dataclass
class Yazi:
    x0: float
    y0: float
    x1: float
    y1: float
    punto: float
    metin: str

    @property
    def xm(self):
        return (self.x0 + self.x1) / 2

    @property
    def ym(self):
        return (self.y0 + self.y1) / 2


@dataclass
class Katalog:
    form: str
    alanlar: list[Alan] = field(default_factory=list)
    sayfa_sayisi: int = 0

    def ada_gore(self) -> dict[str, Alan]:
        return {a.ad: a for a in self.alanlar}


_ONBELLEK: dict[str, Katalog] = {}


def katalog(form: str) -> Katalog:
    if form not in _ONBELLEK:
        with pymupdf.open(form_yolu(form)) as d:
            _ONBELLEK[form] = katalog_olustur(form, d)
    return _ONBELLEK[form]


def _yazilar(sayfa) -> list[Yazi]:
    sonuc = []
    for b in sayfa.get_text("dict")["blocks"]:
        for l in b.get("lines", []):
            if l.get("dir", (1, 0))[0] < 0.9:          # dikey yazılar (döndürülmüş başlıklar)
                continue
            for s in l["spans"]:
                t = s["text"].strip()
                if t:
                    x0, y0, x1, y1 = s["bbox"]
                    sonuc.append(Yazi(x0, y0, x1, y1, s["size"], t))
    return sonuc


_BOLUM = re.compile(r"^(\d{1,2})\.$")


def katalog_olustur(form: str, d) -> Katalog:
    k = Katalog(form, sayfa_sayisi=d.page_count)
    for si, sayfa in enumerate(d):
        yazilar = _yazilar(sayfa)
        ws = [w for w in sayfa.widgets()]
        alanlar = [Alan(w.field_name, si, tuple(w.rect), w.text_fontsize or 8) for w in ws]
        # numaralı maddeler: "9." + yanındaki yazı
        bolumler = []
        for y in yazilar:
            m = _BOLUM.match(y.metin)
            if m and y.x0 < 60 and y.punto >= 7.5:
                yan = sorted([z for z in yazilar if abs(z.ym - y.ym) < 2.5 and 0 <= z.x0 - y.x1 < 12],
                             key=lambda z: z.x0)
                bolumler.append((y.y0, int(m.group(1)), yan[0].metin if yan else ""))
            else:
                m2 = re.match(r"^(\d{1,2})\.\s+(\S.*)$", y.metin)
                if m2 and y.x0 < 60 and y.punto >= 7.5:
                    bolumler.append((y.y0, int(m2.group(1)), m2.group(2)))
        bolumler = [(y, n, re.sub(r"\s+", " ", re.sub(r"\s+\(a\).*$|_{3,}.*$", "", t)).strip()) for y, n, t in bolumler]
        bolumler.sort()
        for a in alanlar:
            x0, y0, x1, y1 = a.rect
            ustte = [b for b in bolumler if b[0] <= min(y1, (y0 + y1) / 2 + 4)]
            if ustte:
                a.bolum, a.bolum_metni = ustte[-1][1], ustte[-1][2]
        basliklar = sorted([(y.y0, y.metin) for y in yazilar if y.metin.isupper() and
                            re.match(r"^(CERTIFICATE|DESIGN|SHOP|FIELD|STAMPING)", y.metin)])
        for a in alanlar:
            ust = [b for b in basliklar if b[0] <= a.rect[1]]
            if ust:
                a.blok = ust[-1][1]
        _tablolari_bul(alanlar, yazilar)
        for a in alanlar:
            if not a.sutun:
                _etiket_bul(a, alanlar, yazilar)
        ust = sorted([a for a in alanlar if a.rect[1] < 85 and a.rect[0] > 440 and a.rect[2] - a.rect[0] < 60],
                     key=lambda a: a.rect[0])
        if len(ust) >= 2:      # "Page __ of __"
            for a, ad in zip(ust[:2], ("Page", "of (total pages)")):
                a.etiket, a.alt, a.bolum, a.bolum_metni, a.sutun, a.blok = ad, "", 0, "", "", ""
        k.alanlar.extend(alanlar)
    return k


def _ortusme(a0, a1, b0, b1) -> float:
    return max(0.0, min(a1, b1) - max(a0, b0))


def _tablolari_bul(alanlar: list[Alan], yazilar: list[Yazi]):
    """Dikey yönde art arda dizilmiş, aynı sütundaki küçük alanlar tablo sütunudur."""
    kume = sorted(alanlar, key=lambda a: (a.rect[1], a.rect[0]))
    sutunlar: list[list[Alan]] = []
    for a in kume:
        x0, y0, x1, y1 = a.rect
        if (y1 - y0) > 20 or a.punto > 7.6:      # tablo hücreleri 7 pt, satır alanları 8 pt
            continue
        for s in sutunlar:
            son = s[-1]
            sx0, sy0, sx1, sy1 = son.rect
            gen = min(x1 - x0, sx1 - sx0)
            if gen > 0 and _ortusme(x0, x1, sx0, sx1) >= 0.6 * gen and -4 <= y0 - sy1 <= 6 \
                    and abs((x1 - x0) - (sx1 - sx0)) < 0.5 * max(x1 - x0, sx1 - sx0):
                s.append(a)
                break
        else:
            sutunlar.append([a])
    for s in sutunlar:
        ust = s[0]
        x0, y0, x1, y1 = ust.rect
        # sütun başlığı: üstteki küçük yazılar (en fazla 45 pt yukarıda), orta noktası alan genişliğinde
        bas = [y for y in yazilar if y.punto <= 7.1 and y.y1 <= y0 + 1.5 and y0 - y.y1 < 34
               and x0 - 2 <= y.xm <= x1 + 2 and not y.metin.startswith("(a)") and y.metin not in ("(a)", "(b)")]
        tek = len(s) == 1
        if tek and not bas:
            continue
        if tek:
            # tek satırlık alan: yalnızca hemen üstünde başlık bandı varsa tablo say
            yakin = [y for y in bas if y0 - y.y1 < 12]
            if not yakin or any(y.punto >= 7.5 for y in yakin):
                continue
        bas.sort(key=lambda y: (round(y.y0), y.x0))
        # en alttaki başlık satırları sütun adı, üsttekiler grup adı
        if bas:
            en_alt = max(y.y0 for y in bas)
            alt_satir = [y for y in bas if en_alt - y.y0 < 9]
            ust_satir = [y for y in bas if en_alt - y.y0 >= 9 and en_alt - y.y0 < 22]
            # "Full, Spot," + "None" gibi iki satıra bölünmüş başlıkları birleştir
            sutun_adi = " ".join(y.metin for y in sorted(alt_satir, key=lambda y: (round(y.y0 / 3), y.x0)))
            if ust_satir:
                ust_ad = " ".join(y.metin for y in sorted(ust_satir, key=lambda y: (round(y.y0), y.x0)))
                if sutun_adi.startswith("None") or sutun_adi.startswith("Bottom") or len(sutun_adi) <= 4 and \
                        ust_ad.endswith(","):
                    sutun_adi = ust_ad + " " + sutun_adi
                else:
                    ust_ad_s = ust_ad
                    for a in s:
                        a.ust_sutun = ust_ad_s
        else:
            sutun_adi = ""
        # grup başlığı (ör. "Thickness" iki sütunun üstünde ortalanmış) - ortası alan dışında kalabilir
        if not any(a.ust_sutun for a in s):
            grup = [y for y in yazilar if y.punto <= 7.1 and 9 <= y0 - y.y1 < 24 and
                    _ortusme(y.x0 - 8, y.x1 + 8, x0, x1) > 0 and y not in bas]
            if grup:
                g = min(grup, key=lambda y: y0 - y.y1)
                for a in s:
                    a.ust_sutun = g.metin
        # tablo başlığı ("Body Flanges on Shells")
        baslik = [y for y in yazilar if "Flanges on" in y.metin and y.y1 <= y0 and y0 - y.y1 < 50]
        tablo = baslik[-1].metin if baslik else ""
        for i, a in enumerate(s, start=1):
            a.sutun = sutun_adi or "?"
            a.satir = i
            a.tablo = tablo
            ax0, ay0, ax1, ay1 = a.rect
            sol = [y for y in yazilar if re.fullmatch(r"\([a-z]\)", y.metin) and abs(y.ym - (ay0 + ay1) / 2) < 5
                   and y.x1 <= ax0 + 2 and ax0 - y.x1 < 40]
            if sol:
                a.satir_etiketi = sol[-1].metin


def _etiket_bul(a: Alan, alanlar: list[Alan], yazilar: list[Yazi]):
    x0, y0, x1, y1 = a.rect
    ym = (y0 + y1) / 2
    # alt açıklama: alanın hemen altındaki küçük yazı, yatayda alanla çakışan
    alt = [y for y in yazilar if y.punto <= 7.1 and -3 <= y.y0 - y1 <= 9 and
           _ortusme(y.x0, y.x1, x0, x1) >= 0.5 * min(y.x1 - y.x0, x1 - x0)]
    if alt:
        ilk = min(y.y0 for y in alt)
        a.alt = " ".join(y.metin for y in sorted([y for y in alt if y.y0 - ilk < 3], key=lambda y: y.x0))
    # sol etiket: aynı satırda, alanın solunda, arada başka alan olmayan yazılar
    soldaki_alan = max([b.rect[2] for b in alanlar if b is not a and abs((b.rect[1] + b.rect[3]) / 2 - ym) < 5
                        and b.rect[2] <= x0 + 1], default=0)
    sol = [y for y in yazilar if y.punto >= 6.5 and abs(y.ym - ym) < 5.5 and y.x1 <= x0 + 3 and y.x0 >= soldaki_alan - 2]
    sol = [y for y in sol if not _BOLUM.match(y.metin)]
    if sol:
        a.etiket = " ".join(y.metin for y in sorted(sol, key=lambda y: y.x0))
        a.etiket = re.sub(r"^\d{1,2}\.\s+", "", a.etiket)


if __name__ == "__main__":
    import sys
    for f in (sys.argv[1:] or FORMLAR):
        kt = katalog(f)
        print(f"===== {f} ({len(kt.alanlar)} alan)")
        for a in sorted(kt.alanlar, key=lambda a: (a.sayfa, round(a.rect[1]), a.rect[0])):
            print(f"{a.sayfa} {a.ad[:38]:38} | {a.aciklama}")
