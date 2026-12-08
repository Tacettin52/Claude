"""Kaynağın birleştirdiği parçaları çizim geometrisinden ve BOM ölçülerinden bulma.

Poz balonları çoğu zaman yalnız 3B (izometrik) görünüşte bulunur. Teknik görünüşte kaynağın
hangi parçaları birleştirdiğini anlamak için imalatçı gibi düşünürüz: kaynak ucunda birleşen
her parçanın kalınlığı ve görünen boyu ölçülür (görünüş ölçeği ile mm'ye çevrilir).
Bu ölçüler BOM'daki "Size / Ölçü" sütunuyla (ör. 320x180x10, 25x377.6x3) karşılaştırılır.
"""
import math
import re

PT_MM = 25.4 / 72  # 1 pt kağıtta kaç mm

OLCEK_RE = re.compile(r"(?<![\d.,])1\s*:\s*(\d+(?:[.,]\d+)?)(?![\d.,])")
OLCEK_KELIME_RE = re.compile(r"(?i)^(scale|ma(ß|ss)stab|ölçek|olcek|échelle|echelle|escala|scala)\b")


def bom_olculeri(bom):
    """{poz: [mm, ...]} — kaynaklanan pozların Size/Ölçü değerleri (tanımdaki 20x20 gibi de)."""
    sonuc = {}
    for poz, b in (bom or {}).items():
        if not b.get("kaynakli"):
            continue
        metin = b.get("olcu") or ""
        if not metin:
            m = re.search(r"\d+(?:[.,]\d+)?\s*[x×*]\s*\d+(?:[.,]\d+)?(?:\s*[x×*]\s*\d+(?:[.,]\d+)?)?", b.get("tanim", ""))
            metin = m.group(0) if m else ""
        sayilar = [float(s.replace(",", ".")) for s in re.findall(r"\d+(?:[.,]\d+)?", metin)]
        if sayilar:
            sonuc[poz] = sayilar
    return sonuc


def _esit(a, b):
    return abs(a - b) <= max(0.6, 0.06 * b)


class Olcekler:
    """Görünüş ölçekleri: 'A-A ( 1 : 2 )' gibi etiketler o görünüşe, başlıktaki 'Scale 1 : 5' geri kalanına."""

    def __init__(self, sv, gorunus_kutulari):
        self.genel = None
        etiketler = []
        olcek_kelimeleri = [s for s in sv.satirlar if OLCEK_KELIME_RE.match(s[4].strip())]
        for x0, y0, x1, y1, t in sv.satirlar:
            m = OLCEK_RE.search(t)
            if not m:
                continue
            deger = float(m.group(1).replace(",", "."))
            if deger <= 0:
                continue
            yakin_kelime = any(abs(k[1] - y0) < 15 and -5 < x0 - k[2] < 80 or (0 < y0 - k[3] < 20 and abs(x0 - k[0]) < 60)
                               for k in olcek_kelimeleri)
            if yakin_kelime or (OLCEK_KELIME_RE.match(t.strip()) and self.genel is None):
                self.genel = deger
            elif "(" in t or re.search(r"[A-Z]\s*-\s*[A-Z]|^[A-Z]\b|\bM\b", t):
                etiketler.append(((x0 + x1) / 2, (y0 + y1) / 2, deger))
        # etiketi altındaki (yatayda çakışan) en yakın görünüşe ata
        self.gorunus_olcek = {}
        for ex, ey, deger in etiketler:
            en, en_d = None, 1e9
            for v, (bx0, by0, bx1, by1) in gorunus_kutulari.items():
                if bx0 - 40 <= ex <= bx1 + 40 and ey <= by1:
                    d = max(0.0, by0 - ey)
                    if d < en_d and d < 200:
                        en, en_d = v, d
            if en is not None and en not in self.gorunus_olcek:
                self.gorunus_olcek[en] = deger

    def mm(self, gorunus):
        """1 pt kağıt mesafesinin o görünüşte kaç mm gerçek ölçü olduğu."""
        return PT_MM * (self.gorunus_olcek.get(gorunus) or self.genel or 1.0)


def _uyeler(segler, T, r):
    """T yakınındaki parça kesitleri: paralel kalın çizgi çiftleri.
    Dönen: [(kalınlık_pt, boy_pt, T'ye uzaklık_pt)]"""
    yakin = []
    for a, b in segler:
        L = math.dist(a, b)
        if L < 1.0:
            continue
        if _nokta_dogru(T, a, b) <= r:
            yakin.append((a, b, L))
    sonuc = []
    for i in range(len(yakin)):
        a1, b1, L1 = yakin[i]
        u = ((b1[0] - a1[0]) / L1, (b1[1] - a1[1]) / L1)
        n = (-u[1], u[0])
        for j in range(i + 1, len(yakin)):
            a2, b2, L2 = yakin[j]
            v = ((b2[0] - a2[0]) / L2, (b2[1] - a2[1]) / L2)
            if abs(u[0] * v[1] - u[1] * v[0]) > 0.035:  # ~2°
                continue
            d1 = (a2[0] - a1[0]) * n[0] + (a2[1] - a1[1]) * n[1]
            d2 = (b2[0] - a1[0]) * n[0] + (b2[1] - a1[1]) * n[1]
            if abs(d1 - d2) > 0.5:
                continue
            d = abs(d1 + d2) / 2
            if d < 0.8:
                continue  # aynı çizgi (çift çizilmiş)
            # izdüşüm çakışması
            p1 = sorted((0.0, L1))
            q = sorted(((a2[0] - a1[0]) * u[0] + (a2[1] - a1[1]) * u[1],
                        (b2[0] - a1[0]) * u[0] + (b2[1] - a1[1]) * u[1]))
            ort = min(p1[1], q[1]) - max(p1[0], q[0])
            if ort < min(L1, L2) * 0.5:
                continue
            # aralarında başka paralel çizgi varsa tek parça değildir
            ara = False
            for k, (a3, b3, L3) in enumerate(yakin):
                if k in (i, j):
                    continue
                w = ((b3[0] - a3[0]) / L3, (b3[1] - a3[1]) / L3)
                if abs(u[0] * w[1] - u[1] * w[0]) > 0.035:
                    continue
                e = ((a3[0] + b3[0]) / 2 - a1[0]) * n[0] + ((a3[1] + b3[1]) / 2 - a1[1]) * n[1]
                lo, hi = sorted((0.0, (d1 + d2) / 2))
                if lo + 0.4 < e < hi - 0.4:
                    s3 = ((a3[0] + b3[0]) / 2 - a1[0]) * u[0] + ((a3[1] + b3[1]) / 2 - a1[1]) * u[1]
                    if max(p1[0], q[0]) - 1 <= s3 <= min(p1[1], q[1]) + 1:
                        ara = True
                        break
            if ara:
                continue
            # bant (iki çizgi arası) T'ye ne kadar yakın
            m1 = ((a1[0] + b1[0]) / 2 + n[0] * (d1 + d2) / 4, (a1[1] + b1[1]) / 2 + n[1] * (d1 + d2) / 4)
            uz = max(0.0, min(_nokta_dogru(T, a1, b1), _nokta_dogru(T, a2, b2)) - 0.5)
            sonuc.append((d, max(L1, L2), uz))
    return sonuc


def _nokta_dogru(T, a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]
    L = dx * dx + dy * dy
    if L < 1e-9:
        return math.hypot(T[0] - a[0], T[1] - a[1])
    t = max(0.0, min(1.0, ((T[0] - a[0]) * dx + (T[1] - a[1]) * dy) / L))
    return math.hypot(T[0] - a[0] - t * dx, T[1] - a[1] - t * dy)


def parca_tahmin(segler, T, mm_pt, olculer, r):
    """T'deki kaynağın birleştirdiği en olası pozlar: [(poz, puan)] (en iyi önce)."""
    puan = {}
    for d, L, uz in _uyeler(segler, T, r):
        dm, Lm = d * mm_pt, L * mm_pt
        yakinlik = max(0.2, 1 - uz / r)
        for poz, D in olculer.items():
            for i, a in enumerate(D):
                if not _esit(dm, a):
                    continue
                p = 1.0
                if any(_esit(Lm, b) for j, b in enumerate(D) if j != i):
                    p = 3.0  # hem kalınlık hem boy tuttu
                # kalınlık BOM'daki en küçük ölçüyse (sac kalınlığı) biraz daha güvenilir
                if a == min(D):
                    p += 0.5
                puan[poz] = max(puan.get(poz, 0), p + yakinlik)
                break
    return sorted(puan.items(), key=lambda x: -x[1])


def parcalari_ata(sv, kaynaklar, bom, segler_kalin, gorunus, gorunus_kutulari):
    """Pozu belli olmayan kaynaklara geometriden poz önerir (en çok 2 parça)."""
    olculer = bom_olculeri(bom)
    if not olculer:
        return
    olc = Olcekler(sv, gorunus_kutulari)
    olcek = max(sv.rect.width, sv.rect.height)
    r = olcek / 70
    for k in kaynaklar:
        al = k.setdefault("alanlar", {})
        mevcut = re.findall(r"Poz\s?(\w+)", al.get("parca", "") or "")
        if len(mevcut) >= 2:
            continue
        T = (k["x"], k["y"])
        v = gorunus(*T)
        tahmin = parca_tahmin(segler_kalin, T, olc.mm(v), olculer, r)
        secilen = list(mevcut)
        tahmin = [(p, q) for p, q in tahmin if p not in secilen]
        while len(secilen) < 2 and tahmin:
            bos = 2 - len(secilen)
            poz, p = tahmin[0]
            esit = [q for q, pp in tahmin if abs(pp - p) < 0.25]
            if len(esit) <= bos:  # eşit puanlılar boş yerlere sığıyorsa hepsi birleşen parçadır
                secilen += esit
                tahmin = [t for t in tahmin if t[0] not in esit]
                continue
            al["_parca_aday"] = " / ".join("Poz " + q for q in esit)  # belirsiz: kullanıcı seçsin
            break
        if secilen and secilen != mevcut:
            al["parca"] = " + ".join("Poz " + p for p in secilen)
            if not mevcut:
                k["parca_kaynagi"] = "geometri+BOM"
