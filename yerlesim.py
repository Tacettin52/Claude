"""Kaynak etiketi (FW001 kutusu) geometrisi ve çizimde boş yere otomatik yerleştirme.

Etiket stili, örnek kaynak haritalarından alınmıştır:
  - kutu içinde numara, kutudan kırık kılavuz çizgisi, kaynağı gösteren açık ok ucu
  - FW (köşe) kırmızı, BW (alın) mavi
"""
import math

import pymupdf

RENKLER = {
    "FW": ("#db2b26", "#f86464"),  # yazı, kutu/çizgi
    "BW": ("#0000ff", "#0000ff"),
}
VARSAYILAN_RENK = ("#db2b26", "#f86464")


def yazi_boyu(olcek):
    """Sayfa boyutuna göre yazı yüksekliği (A0/A1: 18 pt, A3: 9 pt)."""
    return max(8.0, min(18.0, olcek / 132.0))


def renk(sinif):
    return RENKLER.get((sinif or "").upper(), VARSAYILAN_RENK)


def kutu_olcu(metinler, fs):
    gen = max(pymupdf.get_text_length(m, fontname="helv", fontsize=fs) for m in metinler)
    return gen + fs * 0.45, fs * (1.2 * len(metinler) + 0.2)


def kilavuz(tip, merkez, w, h, fs):
    """Ok ucundan kutuya giden kırık çizgi: (tip, dirsek, kutu kenarı)."""
    vx, vy = tip[0] - merkez[0], tip[1] - merkez[1]
    if abs(vy) * w >= abs(vx) * h:  # kutunun altında/üstünde
        s = 1 if vy > 0 else -1
        bag = (merkez[0], merkez[1] + s * h / 2)
        dirsek = (bag[0], bag[1] + s * fs * 0.67)
    else:
        s = 1 if vx > 0 else -1
        bag = (merkez[0] + s * w / 2, merkez[1])
        dirsek = (bag[0] + s * fs * 0.67, bag[1])
    return tip, dirsek, bag


def ok_ucu(tip, onceki, fs):
    """Açık (V) ok ucu: iki kısa çizginin uç noktaları."""
    dx, dy = onceki[0] - tip[0], onceki[1] - tip[1]
    l = math.hypot(dx, dy) or 1
    dx, dy = dx / l, dy / l
    L = fs * 0.5
    a = math.radians(22)
    sonuc = []
    for s in (1, -1):
        c, si = math.cos(s * a), math.sin(s * a)
        sonuc.append((tip[0] + L * (dx * c - dy * si), tip[1] + L * (dx * si + dy * c)))
    return sonuc


# ------------------------------------------------------------------ otomatik yerleştirme
def _seg_kutu_kesisir(p1, p2, r):
    """Çizgi parçası dikdörtgeni kesiyor mu (Liang–Barsky)."""
    x0, y0, x1, y1 = p1.x, p1.y, p2.x, p2.y
    dx, dy = x1 - x0, y1 - y0
    t0, t1 = 0.0, 1.0
    for p, q in ((-dx, x0 - r.x0), (dx, r.x1 - x0), (-dy, y0 - r.y0), (dy, r.y1 - y0)):
        if p == 0:
            if q < 0:
                return False
        else:
            t = q / p
            if p < 0:
                t0 = max(t0, t)
            else:
                t1 = min(t1, t)
            if t0 > t1:
                return False
    return True


def etiketleri_yerlestir(sv, kaynaklar):
    """Her kaynağın kutusunu, çizgi ve yazıların en az olduğu yakın bir yere koyar (dx, dy)."""
    from makine import Izgara

    olcek = max(sv.rect.width, sv.rect.height)
    fs = yazi_boyu(olcek)
    seg = sv.segmentler
    iz = Izgara(seg, 60)
    yazilar = [pymupdf.Rect(k[:4]) for k in sv.kelimeler]
    yiz = Izgara([(pymupdf.Point(r.x0, r.y0), pymupdf.Point(r.x1, r.y1), 0) for r in yazilar], 60)
    sayfa = sv.rect
    konan = []  # yerleşmiş kutular

    for k in kaynaklar:
        w, h = kutu_olcu([str(k.get("no") or "FW000")], fs)
        tip = (k["x"], k["y"])
        en_iyi, en_puan = None, None
        for mesafe in (3.5, 5, 7, 9.5, 13):
            for aci in range(0, 360, 20):
                r_ = math.radians(aci)
                cx = tip[0] + math.cos(r_) * mesafe * fs
                cy = tip[1] - math.sin(r_) * mesafe * fs
                kutu = pymupdf.Rect(cx - w / 2 - 2, cy - h / 2 - 2, cx + w / 2 + 2, cy + h / 2 + 2)
                if not sayfa.contains(kutu):
                    continue
                puan = mesafe * 0.6
                for i in iz.kutuda(kutu):
                    s = seg[i]
                    if _seg_kutu_kesisir(s[0], s[1], kutu):
                        puan += 1.0 + s[2]
                for i in yiz.kutuda(kutu):
                    if yazilar[i].intersects(kutu):
                        puan += 4
                for b in konan:
                    if b.intersects(kutu):
                        puan += 60
                if en_puan is None or puan < en_puan:
                    en_iyi, en_puan = (cx - tip[0], cy - tip[1]), puan
        if en_iyi is None:
            en_iyi = (fs * 4, -fs * 4)
        k["dx"], k["dy"] = en_iyi
        c = (tip[0] + en_iyi[0], tip[1] + en_iyi[1])
        konan.append(pymupdf.Rect(c[0] - w / 2, c[1] - h / 2, c[0] + w / 2, c[1] + h / 2))
    return kaynaklar
