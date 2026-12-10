"""PDF'ten konumlu metin okuma: kelimeleri satırlara, satırları hücrelere ayırır.

CAD çıktısı çizimlerde her kelime ayrı blok olabildiği için PyMuPDF'in blok/satır yapısına
güvenilmez; kelimeler y konumuna göre satırlara, aradaki büyük boşluklara göre hücrelere bölünür.
Döndürülmüş (dikey) yazılar ayrı satır grubu olarak okunur.
"""
from __future__ import annotations

import os
import re
from dataclasses import dataclass, field

import pymupdf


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


def oku(yol: str, tur: str, ilerleme=None) -> Belge:
    """ilerleme(sayfa_index, sayfa_sayisi) her sayfadan sonra çağrılır."""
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
            yatay, dikey = [], []
            for x0, y0, x1, y1, w, *_ in sayfa.get_text("words", flags=pymupdf.TEXT_DEHYPHENATE):
                w = w.strip()
                if not w:
                    continue
                # dikey yazı: kutu dar ve uzunsa
                if (x1 - x0) < (y1 - y0) * 0.5 and len(w) > 2:
                    dikey.append((-y1, x0, -y0, x1, w))
                else:
                    yatay.append((x0, y0, x1, y1, w))
            if not yatay and not dikey:
                b.metinsiz_sayfa += 1
            b.satirlar += _satirlara_ayir(yatay, i)
            b.satirlar += _satirlara_ayir(dikey, i)
            if ilerleme:
                ilerleme(i + 1, doc.page_count)
    return b


_TR = str.maketrans({"İ": "I", "ı": "i", "Ş": "S", "ş": "s", "Ğ": "G", "ğ": "g", "Ü": "U", "ü": "u",
                     "Ö": "O", "ö": "o", "Ç": "C", "ç": "c", "º": "°", "˚": "°", "–": "-", "—": "-",
                     "’": "'", "“": '"', "”": '"', " ": " "})


def sade(metin: str) -> str:
    """Karşılaştırma için: Türkçe harfleri sadeleştir, büyük harf, tek boşluk."""
    return re.sub(r"\s+", " ", metin.translate(_TR)).upper().strip()
