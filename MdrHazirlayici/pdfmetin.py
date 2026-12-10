"""PDF'ten konumlu metin okuma: kelimeleri satırlara, satırları hücrelere ayırır.

CAD çıktısı çizimlerde her kelime ayrı blok olabildiği için PyMuPDF'in blok/satır yapısına
güvenilmez; kelimeler y konumuna göre satırlara, aradaki büyük boşluklara göre hücrelere bölünür.
Döndürülmüş (dikey) yazılar ayrı satır grubu olarak okunur.
"""
from __future__ import annotations

import os
import re
import time
from dataclasses import dataclass, field

import pymupdf

import ocr


@dataclass
class Hucre:
    metin: str
    x0: float
    x1: float


@dataclass
class Satir:
    sayfa: int
    y: float
    hucreler: list[Hucre]
    yukseklik: float = 0.0

    @property
    def metin(self) -> str:
        return "  ".join(h.metin for h in self.hucreler)


@dataclass
class Belge:
    yol: str
    tur: str                       # "cizim" / "hesap"
    sayfa_sayisi: int = 0
    satirlar: list[Satir] = field(default_factory=list)
    hata: str = ""
    metinsiz_sayfa: int = 0
    ocr_sayfa: int = 0          # OCR ile okunan sayfa sayısı
    ocr_sure: float = 0.0
    ocr_hata: str = ""

    @property
    def ad(self) -> str:
        return os.path.basename(self.yol)

    def kaynak(self, sayfa: int) -> str:
        return f"{'çizim' if self.tur == 'cizim' else 'hesap'}: {self.ad} s.{sayfa + 1}"

    @property
    def tum_metin(self) -> str:
        return "\n".join(s.metin for s in self.satirlar)


def _satirlara_ayir(kelimeler, sayfa_no: int) -> list[Satir]:
    """kelimeler: (x0, y0, x1, y1, metin) listesi (yatay okunacak şekilde döndürülmüş)."""
    if not kelimeler:
        return []
    kelimeler = sorted(kelimeler, key=lambda k: ((k[1] + k[3]) / 2, k[0]))
    gruplar: list[list] = []
    for k in kelimeler:
        yc, h = (k[1] + k[3]) / 2, max(1.0, k[3] - k[1])
        if gruplar:
            g = gruplar[-1]
            gyc = sum((x[1] + x[3]) / 2 for x in g) / len(g)
            gh = max(1.0, sum(x[3] - x[1] for x in g) / len(g))
            if abs(yc - gyc) <= 0.45 * min(h, gh) + 0.3:
                g.append(k)
                continue
        gruplar.append([k])
    satirlar = []
    for g in gruplar:
        g.sort(key=lambda k: k[0])
        h = max(1.0, sum(x[3] - x[1] for x in g) / len(g))
        hucreler: list[Hucre] = []
        for k in g:
            if hucreler and k[0] - hucreler[-1].x1 <= 1.6 * h * 0.6 + 1.0:
                hucreler[-1].metin += " " + k[4]
                hucreler[-1].x1 = max(hucreler[-1].x1, k[2])
            else:
                hucreler.append(Hucre(k[4], k[0], k[2]))
        y = sum((x[1] + x[3]) / 2 for x in g) / len(g)
        satirlar.append(Satir(sayfa_no, y, hucreler, h))
    return satirlar


def _kelimeler(sayfa):
    """Kelimeleri yazı yönüne göre üç gruba ayırır ve her grubu yatay okunacak şekilde döndürür.

    Yön, PyMuPDF'in satır yön vektöründen (dir) alınır; böylece "NO" gibi kısa kelimeler de
    ait oldukları dikey satıra girer. dir=(0,1): yukarıdan aşağı, dir=(0,-1): aşağıdan yukarı okunur.
    """
    tp = sayfa.get_textpage(flags=pymupdf.TEXT_DEHYPHENATE)
    yonler = {}
    for blk in sayfa.get_text("dict", textpage=tp)["blocks"]:
        if blk.get("type", 0) != 0:
            continue
        for li, ln in enumerate(blk.get("lines", [])):
            yonler[(blk.get("number"), li)] = ln.get("dir", (1, 0))
    yatay, asagi, yukari = [], [], []
    for x0, y0, x1, y1, w, bn, ln, *_ in sayfa.get_text("words", textpage=tp):
        w = w.strip()
        if not w:
            continue
        dx, dy = yonler.get((bn, ln), (1, 0))
        if abs(dy) > 0.9 and dy > 0:
            asagi.append((y0, -x1, y1, -x0, w))
        elif abs(dy) > 0.9:
            yukari.append((-y1, x0, -y0, x1, w))
        elif abs(dx) < 0.1 and (x1 - x0) < (y1 - y0) * 0.5 and len(w) > 2:   # yön bilgisi yoksa
            yukari.append((-y1, x0, -y0, x1, w))
        else:
            yatay.append((x0, y0, x1, y1, w))
    return yatay, asagi, yukari


def oku(yol: str, tur: str, ilerleme=None, ocr_kullan: bool = True) -> Belge:
    """ilerleme(biten_sayfa, sayfa_sayisi, ek_bilgi="") her sayfadan (OCR'da her karodan) sonra çağrılır.

    Yazıları çizgiye çevrilmiş çizim sayfaları (AutoCAD SHX) ocr_kullan açıksa OCR ile okunur."""
    b = Belge(yol, tur)
    try:
        doc = pymupdf.open(yol)
    except Exception as e:  # bozuk / şifreli PDF
        b.hata = f"PDF açılamadı: {e}"
        return b
    with doc:
        if doc.needs_pass:
            b.hata = "PDF şifreli"
            return b
        b.sayfa_sayisi = doc.page_count
        for i, sayfa in enumerate(doc):
            yatay, asagi, yukari = _kelimeler(sayfa)
            if ocr_kullan and tur == "cizim" and ocr.gerekli_mi(sayfa, len(yatay) + len(asagi) + len(yukari)):
                if ocr.kullanilabilir():
                    def karo(k, n, i=i):
                        if ilerleme:
                            ilerleme(i + k / (n + 1), doc.page_count, f"OCR karo {k}/{n}")
                    t0 = time.time()
                    ocr_kelime = ocr.sayfa_oku(sayfa, karo)
                    b.ocr_sayfa += 1
                    b.ocr_sure += time.time() - t0
                    b.satirlar += [s for s in _satirlara_ayir(ocr_kelime, i) if _ocr_temiz(s)]
                else:
                    b.ocr_hata = ocr.hata()
            if not yatay and not asagi and not yukari and not b.ocr_sayfa:
                b.metinsiz_sayfa += 1
            b.satirlar += _satirlara_ayir(yatay, i)
            b.satirlar += _satirlara_ayir(asagi, i)
            b.satirlar += _satirlara_ayir(yukari, i)
            if ilerleme:
                ilerleme(i + 1, doc.page_count, "")
    return b


def _ocr_temiz(s: Satir) -> bool:
    """Tek karakterlik / yalnız işaret içeren OCR gürültüsünü at."""
    for h in s.hucreler:
        h.metin = h.metin.replace("℃", "°C").replace("（", "(").replace("）", ")").replace("一", "-")
        # OCR'nin rakam yanındaki O harfi: "9OO°C" -> "900°C"
        h.metin = re.sub(r"(?<=\d)[Oo]+(?=\s*(?:°|MM\b|mm\b|$|\s))", lambda m: "0" * len(m.group()), h.metin)
    return any(len(h.metin.strip()) > 1 for h in s.hucreler)


_TR = str.maketrans({"İ": "I", "ı": "i", "Ş": "S", "ş": "s", "Ğ": "G", "ğ": "g", "Ü": "U", "ü": "u",
                     "Ö": "O", "ö": "o", "Ç": "C", "ç": "c", "º": "°", "˚": "°", "℃": "°C", "–": "-", "—": "-",
                     "’": "'", "“": '"', "”": '"', " ": " "})


def sade(metin: str) -> str:
    """Karşılaştırma için: Türkçe harfleri sadeleştir, büyük harf, tek boşluk."""
    return re.sub(r"\s+", " ", metin.translate(_TR)).upper().strip()
