"""PDF çizimden kaynak noktası adaylarını otomatik tespit eder.

Tüm koordinatlar sayfanın EKRANDA GÖRÜNDÜĞÜ hâline göredir (döndürme uygulanmış,
birim: PDF punto). Tespit sezgiseldir; sonuç arayüzde kullanıcı tarafından
düzeltilmek üzere öneri olarak sunulur.
"""
import math
import re
from collections import Counter, defaultdict

import pymupdf

# ---------------------------------------------------------------- metin desenleri
MALZEME_DESENLERI = [
    r"A\s?106\s?(?:GR\.?\s?)?[ABC]?", r"A\s?105N?", r"A\s?234\s?(?:GR\.?\s?)?WP[BC]",
    r"A\s?312\s?(?:TP)?\s?3[01]\dL?", r"A\s?403\s?(?:WP)?\s?3[01]\dL?", r"A\s?182\s?F\s?3[01]\dL?",
    r"A\s?333\s?(?:GR\.?\s?)?6", r"A\s?350\s?LF2", r"A\s?516\s?(?:GR\.?\s?)?\d{2}", r"A\s?53\s?(?:GR\.?\s?)?B",
    r"API\s?5L\s?(?:GR\.?\s?)?(?:B|X\d{2})", r"P\s?2[3-6]5\s?GH", r"P\s?355\s?(?:GH|NL\d|N)",
    r"P\s?265\s?GH", r"S\s?2[37]5\s?(?:JR|J0|J2)?", r"S\s?355\s?(?:JR|J0|J2|K2)\+?N?",
    r"S\s?460\s?\w{0,3}", r"ST\s?3[57](?:\.2)?", r"ST\s?52(?:\.3)?", r"A\s?36\b", r"A\s?572\s?(?:GR\.?\s?)?50",
    r"(?:AISI\s?)?3[01][46]L?\b", r"1\.4301", r"1\.4404", r"1\.4571",
]
MALZEME_RE = re.compile(r"(?<![\w.])(" + "|".join(MALZEME_DESENLERI) + r")(?![\w])", re.I)

CAP_RE = re.compile(
    r"(?<![\w.])(?:(\d{1,2}(?:[.,]\d+)?(?:\s?-\s?\d/\d)?|\d/\d|\d\s\d/\d)\s?(?:\"|''|”|INCH|IN\b)"
    r"|DN\s?(\d{2,4})|NPS\s?(\d{1,2}(?:[.,]\d+)?)|Ø\s?(\d{2,4}(?:[.,]\d+)?)(?:\s?[xX×]\s?(\d{1,2}(?:[.,]\d+)?))?)",
    re.I,
)
SCH_RE = re.compile(r"\b(SCH\.?\s?(?:\d{2,3}S?|XS|XXS|STD)|XS|XXS|STD)\b", re.I)
KALINLIK_RE = re.compile(r"\b(?:t|s|WT)\s?=\s?(\d{1,3}(?:[.,]\d+)?)\s?(?:mm)?\b", re.I)
KOSE_A_RE = re.compile(r"^(?:a\s?=?\s?)(\d{1,2}(?:[.,]\d)?)$", re.I)
KOSE_A_GENIS_RE = re.compile(r"(?<![\w])a\s?=?\s?(\d{1,2}(?:[.,]\d)?)(?:\s?[xX×\-]\s?(\d{2,5}))?(?![\w.])", re.I)
MEVCUT_NO_RE = re.compile(r"^(FW|SW|W|K|SK)\s?-?\s?(\d{1,3})$", re.I)
SAHA_RE = re.compile(r"^(FW|F\.W\.|FIELD\s?WELD|SAHA)$", re.I)
NOZUL_RE = re.compile(r"^(N|M|MH|K|L)\s?(\d{1,2})([A-Z])?$", re.I)
DIKIS_RE = re.compile(
    r"^(LS|CS|L\.S\.|C\.S\.|BOYUNA|ÇEVRESEL|CEVRESEL|LONG\.?|CIRC\.?|LONG\.?SEAM|CIRC\.?SEAM)\s?-?\s?(\d{0,2})$",
    re.I,
)
CIZIM_NO_RE = re.compile(r"\b(?:DWG|DRAWING|ÇİZİM|CIZIM|ISO)\s?(?:NO|N°|NR)?\s?[:.]?\s?([A-Z0-9][A-Z0-9\-_./]{3,})", re.I)
HAT_NO_RE = re.compile(r"\b(\d{1,2}\"?-[A-Z]{1,4}-\d{2,5}(?:-[A-Z0-9]{1,8}){0,3})\b", re.I)
REV_RE = re.compile(r"\bREV(?:\.|ISION)?\s?(?:NO)?\s?[:.]?\s?([A-Z0-9]{1,2})\b", re.I)


# ---------------------------------------------------------------- yardımcılar
def _num(s):
    try:
        return float(str(s).replace(",", "."))
    except (TypeError, ValueError):
        return None


def kesir_inc(s):
    """'1-1/2' / '1 1/2' / '3/4' / '2.5' -> float inç."""
    s = s.strip().replace(",", ".")
    m = re.match(r"^(\d+)\s?[- ]\s?(\d)/(\d)$", s)
    if m:
        return int(m.group(1)) + int(m.group(2)) / int(m.group(3))
    m = re.match(r"^(\d)/(\d)$", s)
    if m:
        return int(m.group(1)) / int(m.group(2))
    return _num(s)


DN_INC = {15: 0.5, 20: 0.75, 25: 1, 32: 1.25, 40: 1.5, 50: 2, 65: 2.5, 80: 3, 90: 3.5, 100: 4,
          125: 5, 150: 6, 200: 8, 250: 10, 300: 12, 350: 14, 400: 16, 450: 18, 500: 20,
          550: 22, 600: 24, 650: 26, 700: 28, 750: 30, 800: 32, 900: 36, 1000: 40, 1200: 48}


def cap_inc(metin):
    """Bir çap metnini inç değerine çevirir (inç-çap hesabı için). Bulamazsa None."""
    if not metin:
        return None
    m = CAP_RE.search(str(metin)) or CAP_RE.search(str(metin) + '"')
    if not m:
        return None
    if m.group(1):
        return kesir_inc(m.group(1))
    if m.group(2):
        dn = int(m.group(2))
        return DN_INC.get(dn, round(dn / 25.0, 2))
    if m.group(3):
        return _num(m.group(3))
    if m.group(4):  # Ø dış çap mm
        od = _num(m.group(4))
        return round(od / 25.4, 2) if od else None
    return None


class SayfaVeri:
    """Bir sayfanın ekran koordinatlarına dönüştürülmüş metin ve çizgileri."""

    # Test amaçlı: renkli (siyah/gri olmayan) çizim ve yazıları yok say
    yoksay_renkli = False

    @staticmethod
    def _renkli(c):
        if c is None:
            return False
        if isinstance(c, int):
            r, g, b = (c >> 16) & 255, (c >> 8) & 255, c & 255
            return max(r, g, b) - min(r, g, b) > 40
        return max(c) - min(c) > 0.15

    def __init__(self, page):
        self.page = page
        self.rect = page.rect
        mat = page.rotation_matrix
        d = page.get_text("dict")
        renkli_kutular = []
        if self.yoksay_renkli:
            for b in d.get("blocks", []):
                for ln in b.get("lines", []):
                    for sp in ln.get("spans", []):
                        if self._renkli(sp.get("color")):
                            renkli_kutular.append(pymupdf.Rect(sp["bbox"]))
        self.kelimeler = []  # (x0,y0,x1,y1,metin)
        for w in page.get_text("words"):
            if renkli_kutular and any(r.contains(pymupdf.Point((w[0] + w[2]) / 2, (w[1] + w[3]) / 2)) for r in renkli_kutular):
                continue
            r = pymupdf.Rect(w[:4]) * mat
            self.kelimeler.append((r.x0, r.y0, r.x1, r.y1, w[4]))
        self.satirlar = []  # satır bazında birleşik metin
        for b in d.get("blocks", []):
            for ln in b.get("lines", []):
                if self.yoksay_renkli and any(self._renkli(sp.get("color")) for sp in ln.get("spans", [])):
                    continue
                t = "".join(s["text"] for s in ln.get("spans", [])).strip()
                if t:
                    r = pymupdf.Rect(ln["bbox"]) * mat
                    self.satirlar.append((r.x0, r.y0, r.x1, r.y1, t))
        self.segmentler = []  # (p1, p2, kalinlik)
        self.dolu_sekiller = []  # (rect, nokta_sayisi, alan)
        try:
            cizimler = page.get_drawings()
        except Exception:
            cizimler = []
        if self.yoksay_renkli:
            cizimler = [c for c in cizimler if not self._renkli(c.get("color")) and not self._renkli(c.get("fill"))]
        self.page_cizimler = cizimler
        duz = page.rotation == 0
        for path in cizimler:
            w = path.get("width") or 0.0
            noktalar = []
            for it in path["items"]:
                if it[0] == "l":
                    p1, p2 = (it[1], it[2]) if duz else (it[1] * mat, it[2] * mat)
                    self.segmentler.append((p1, p2, w))
                    noktalar += [p1, p2]
                elif it[0] == "c":
                    p1, p2 = (it[1], it[4]) if duz else (it[1] * mat, it[4] * mat)
                    self.segmentler.append((p1, p2, w))
                    noktalar += [p1, p2]
                elif it[0] in ("re", "qu"):
                    # dikdörtgen/dörtgen: dört kenarı da çizgi say (sac kesitleri böyle çizilebilir)
                    q = it[1].quad if it[0] == "re" else it[1]
                    k4 = [q.ul, q.ur, q.lr, q.ll] if duz else [q.ul * mat, q.ur * mat, q.lr * mat, q.ll * mat]
                    if w > 0 or path.get("color") is not None:
                        for j in range(4):
                            self.segmentler.append((k4[j], k4[(j + 1) % 4], w))
                    noktalar += [k4[0], k4[2]]
            if path.get("fill") is not None and noktalar:
                r = pymupdf.Rect(path["rect"]) * mat
                self.dolu_sekiller.append((r, len(path["items"]), path))

    def yakin_metin(self, x, y, regex, maks=150):
        """(x,y)'ye en yakın, regex'e uyan satır metnini döndürür."""
        en, en_d = None, maks
        for x0, y0, x1, y1, t in self.satirlar:
            m = regex.search(t)
            if not m:
                continue
            cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
            d = math.hypot(cx - x, cy - y)
            if d < en_d:
                en, en_d = m.group(0).strip(), d
        return en


# ---------------------------------------------------------------- genel bilgiler
def genel_bilgi(doc):
    tum = "\n".join(p.get_text() for p in doc)
    bilgi = {}
    mal = Counter(re.sub(r"\s+", " ", m.group(1).upper()) for m in MALZEME_RE.finditer(tum))
    if mal:
        bilgi["malzeme"] = mal.most_common(1)[0][0]
        bilgi["malzemeler"] = [m for m, _ in mal.most_common(6)]
    m = CIZIM_NO_RE.search(tum)
    if m:
        bilgi["cizim_no"] = m.group(1)
    m = HAT_NO_RE.search(tum)
    if m:
        bilgi["hat_no"] = m.group(1)
    m = REV_RE.search(tum)
    if m:
        bilgi["rev"] = m.group(1)
    return bilgi


# ---------------------------------------------------------------- boru izometrik
def _boru_segmentleri(sv):
    """Boru hattı olabilecek kalın çizgileri seçer."""
    seg = [s for s in sv.segmentler if math.dist(s[0], s[1]) > 0.5]
    if not seg:
        return []
    uzunluk = defaultdict(float)
    for p1, p2, w in seg:
        uzunluk[round(w, 2)] += math.dist(p1, p2)
    genislikler = sorted(uzunluk)
    if len(genislikler) < 2:
        return []  # kalınlık farkı yok -> boru çizgisi ayırt edilemiyor
    toplam = sum(uzunluk.values())
    en_ince = genislikler[0]
    olcek = max(sv.rect.width, sv.rect.height)
    # en kalın, yeterince uzun ve ince çizgilerden belirgin kalın genişlik sınıfı = boru hattı
    for w in reversed(genislikler):
        if w >= max(0.8, en_ince * 1.8) and uzunluk[w] > max(toplam * 0.03, olcek * 0.3):
            sec = w
            break
    else:
        return []
    secilen = [s for s in seg if round(s[2], 2) >= sec * 0.9]
    return _te_bol(secilen, olcek / 800)


def _te_bol(segmentler, tol):
    """Bir hattın ortasına bağlanan branşmanlar için ana hattı o noktada böler (te tespiti)."""
    uclar = [p for s in segmentler for p in s[:2]]
    sonuc = []
    for p1, p2, w in segmentler:
        kesim = []
        for q in uclar:
            if math.dist(q, p1) <= tol * 2 or math.dist(q, p2) <= tol * 2:
                continue
            if _nokta_cizgi((q.x, q.y), p1, p2) <= tol:
                t = math.dist(p1, q) / max(math.dist(p1, p2), 1e-9)
                kesim.append((t, q))
        onceki = p1
        for _, q in sorted(kesim, key=lambda x: x[0]):
            sonuc.append((onceki, pymupdf.Point(q), w))
            onceki = pymupdf.Point(q)
        sonuc.append((onceki, p2, w))
    return sonuc


def _dugumler(segmentler, tol):
    noktalar = []  # [x, y, [(diger_nokta)]]

    def bul(p):
        for n in noktalar:
            if abs(n[0] - p.x) <= tol and abs(n[1] - p.y) <= tol:
                return n
        n = [p.x, p.y, []]
        noktalar.append(n)
        return n

    for p1, p2, _ in segmentler:
        a, b = bul(p1), bul(p2)
        if a is b:
            continue
        a[2].append(b)
        b[2].append(a)
    return noktalar


def _yon(a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]
    l = math.hypot(dx, dy) or 1
    return dx / l, dy / l


def _ofset(n, komsu, mesafe):
    dx, dy = _yon(n, komsu)
    l = math.dist(n[:2], komsu[:2])
    d = min(mesafe, l * 0.35)
    return n[0] + dx * d, n[1] + dy * d


def boru_tespit(sv, uc_noktalari=True):
    adaylar = []
    # 1) Çizimde zaten var olan kaynak numaraları / saha işaretleri
    for x0, y0, x1, y1, t in sv.kelimeler:
        tt = t.strip()
        m = MEVCUT_NO_RE.match(tt)
        if m:
            adaylar.append(dict(x=(x0 + x1) / 2, y=(y0 + y1) / 2, saha=m.group(1).upper() in ("FW", "SK"),
                                mevcut_no=f"{m.group(1).upper()}{int(m.group(2))}", kaynak="çizimdeki no",
                                guven=0.9, alanlar={"parca": ""}))
    if len(adaylar) >= 2:
        return adaylar

    boru = _boru_segmentleri(sv)
    olcek = max(sv.rect.width, sv.rect.height)
    # 2) Boru hattı üzerindeki küçük dolu noktalar (kaynak noktası sembolü)
    noktalar = []
    if boru:
        for r, n_item, _ in sv.dolu_sekiller:
            if 1.0 <= r.width <= olcek / 150 and 0.6 < r.width / max(r.height, 0.01) < 1.6:
                c = (r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2
                for p1, p2, _ in boru:
                    if _nokta_cizgi(c, p1, p2) < r.width:
                        noktalar.append(c)
                        break
    if len(noktalar) >= 2:
        for c in noktalar:
            adaylar.append(dict(x=c[0], y=c[1], kaynak="kaynak noktası sembolü", guven=0.85, alanlar={}))
    elif boru:
        # 3) Boru hattı geometrisi: dirsek / te / uç
        tol = olcek / 800
        mesafe = olcek / 90
        for n in _dugumler(boru, tol):
            komsular = n[2]
            if len(komsular) == 1 and uc_noktalari:
                adaylar.append(dict(x=n[0], y=n[1], kaynak="hat ucu (flanş/kapak?)", guven=0.4,
                                    alanlar={"parca": "Boru-Flanş?"}))
            elif len(komsular) == 2:
                a, b = _yon(n, komsular[0]), _yon(n, komsular[1])
                aci = math.degrees(math.acos(max(-1, min(1, a[0] * b[0] + a[1] * b[1]))))
                if aci < 170:  # yön değişiyor -> dirsek
                    for k in komsular:
                        x, y = _ofset(n, k, mesafe)
                        adaylar.append(dict(x=x, y=y, kaynak="dirsek", guven=0.65, alanlar={"parca": "Boru-Dirsek"}))
            elif len(komsular) >= 3:
                for k in komsular:
                    x, y = _ofset(n, k, mesafe)
                    adaylar.append(dict(x=x, y=y, kaynak="te / branşman", guven=0.6, alanlar={"parca": "Boru-Te"}))

    # Saha kaynağı yazısı (FW) olanları işaretle
    for x0, y0, x1, y1, t in sv.kelimeler:
        if SAHA_RE.match(t.strip()):
            cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
            yakin = min(adaylar, key=lambda a: math.hypot(a["x"] - cx, a["y"] - cy), default=None)
            if yakin and math.hypot(yakin["x"] - cx, yakin["y"] - cy) < olcek / 40:
                yakin["saha"] = True
            else:
                adaylar.append(dict(x=cx, y=cy, saha=True, kaynak="FW yazısı", guven=0.7, alanlar={}))

    # Çap bilgisi: en yakın çap yazısı
    for a in adaylar:
        c = sv.yakin_metin(a["x"], a["y"], CAP_RE, maks=olcek / 6)
        if c:
            a["alanlar"]["cap"] = c
        s = sv.yakin_metin(a["x"], a["y"], SCH_RE, maks=olcek / 6)
        if s:
            a["alanlar"]["et"] = s.upper()
    return adaylar


def _nokta_cizgi(c, p1, p2):
    px, py = c
    x1, y1, x2, y2 = p1.x, p1.y, p2.x, p2.y
    dx, dy = x2 - x1, y2 - y1
    if dx == dy == 0:
        return math.hypot(px - x1, py - y1)
    t = max(0, min(1, ((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)))
    return math.hypot(px - (x1 + t * dx), py - (y1 + t * dy))


# ---------------------------------------------------------------- çelik konstrüksiyon
def _ucgenler(sv):
    """Köşe kaynak sembolü olabilecek küçük dolu üçgenler."""
    olcek = max(sv.rect.width, sv.rect.height)
    sonuc = []
    for r, n_item, path in sv.dolu_sekiller:
        if not (1.5 <= max(r.width, r.height) <= olcek / 60):
            continue
        items = path["items"]
        if 2 <= len(items) <= 3 and all(i[0] == "l" for i in items):
            sonuc.append(((r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2))
    return sonuc


def _ok_ucu(sv, x0, y0, x1, y1):
    """Kaynak ölçüsü yazısının altındaki referans çizgisini ve ona bağlı ok çizgisini
    izleyerek kaynağın gerçek yerini (ok ucunu) bulur."""
    h = y1 - y0
    tol = max(1.0, h * 0.2)
    referans = None
    for p1, p2, _ in sv.segmentler:
        if abs(p1.y - p2.y) > 0.5 or abs(p1.x - p2.x) < h:
            continue
        y = p1.y
        if not (y1 - h * 0.4 <= y <= y1 + h * 0.9):
            continue
        sol, sag = min(p1.x, p2.x), max(p1.x, p2.x)
        if sag < x0 - h * 6 or sol > x1 + h:
            continue
        referans = (p1, p2)
        break
    if not referans:
        return None
    for u in referans:
        for p1, p2, _ in sv.segmentler:
            if abs(p1.y - p2.y) <= 0.5:
                continue
            if math.dist(p1, u) <= tol:
                return p2.x, p2.y
            if math.dist(p2, u) <= tol:
                return p1.x, p1.y
    return None


def celik_tespit(sv):
    adaylar = []
    olcek = max(sv.rect.width, sv.rect.height)
    for x0, y0, x1, y1, t in sv.kelimeler:
        m = MEVCUT_NO_RE.match(t.strip())
        if m:
            adaylar.append(dict(x=(x0 + x1) / 2, y=(y0 + y1) / 2, mevcut_no=f"{m.group(1).upper()}{int(m.group(2))}",
                                saha=m.group(1).upper() in ("FW", "SK"), kaynak="çizimdeki no", guven=0.9, alanlar={}))
    if len(adaylar) >= 2:
        return adaylar

    # a5, a=6, a4x200 gibi kaynak ölçüsü yazıları
    sembol_alanlari = []  # yazı + referans çizgisi bölgesi; üçgen/HV tekrarlarını önlemek için
    for x0, y0, x1, y1, t in sv.satirlar:
        ilk = True
        for m in KOSE_A_GENIS_RE.finditer(t):
            if ilk:
                h = y1 - y0
                sembol_alanlari.append(pymupdf.Rect(x0 - h * 6, y0 - h, x1 + h, y1 + h))
                ilk = False
            alan = {"tip": "Köşe", "olcu": f"a{m.group(1)}"}
            if m.group(2):
                alan["uzunluk"] = m.group(2)
            uc = _ok_ucu(sv, x0, y0, x1, y1)
            if uc:
                adaylar.append(dict(x=uc[0], y=uc[1], kaynak="kaynak sembolü (ok ucu)", guven=0.8, alanlar=alan))
            else:
                adaylar.append(dict(x=x0, y=(y0 + y1) / 2, kaynak="kaynak ölçüsü yazısı", guven=0.7, alanlar=alan))
    # üçgen semboller (yazısız olanlar)
    def sembolde(x, y):
        return any(r.contains(pymupdf.Point(x, y)) for r in sembol_alanlari)

    for c in _ucgenler(sv):
        if sembolde(*c) or any(math.hypot(a["x"] - c[0], a["y"] - c[1]) < olcek / 50 for a in adaylar):
            continue
        adaylar.append(dict(x=c[0], y=c[1], kaynak="köşe kaynak sembolü", guven=0.5, alanlar={"tip": "Köşe"}))
    # HV / V / X / K kaynak hazırlığı yazıları
    for x0, y0, x1, y1, t in sv.kelimeler:
        tt = t.strip().upper()
        if tt in ("HV", "HY", "1/2V", "DHV", "X", "V", "Y", "K") and (x1 - x0) < olcek / 60:
            if sembolde((x0 + x1) / 2, (y0 + y1) / 2) or any(math.hypot(a["x"] - x0, a["y"] - y0) < olcek / 60 for a in adaylar):
                continue
            adaylar.append(dict(x=(x0 + x1) / 2, y=(y0 + y1) / 2, kaynak="ağız hazırlığı yazısı", guven=0.45,
                                alanlar={"tip": f"Alın ({tt})"}))
    return adaylar


# ---------------------------------------------------------------- tank / basınçlı kap
def tank_tespit(sv):
    adaylar = []
    olcek = max(sv.rect.width, sv.rect.height)
    gorulen = set()
    for x0, y0, x1, y1, t in sv.kelimeler:
        tt = t.strip()
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        m = NOZUL_RE.match(tt)
        if m and (x1 - x0) < olcek / 30:
            ad = f"{m.group(1).upper()}{int(m.group(2))}{(m.group(3) or '').upper()}"
            if ad in gorulen:
                continue  # nozul tablosundaki tekrarlar
            gorulen.add(ad)
            d = olcek / 120
            adaylar.append(dict(x=cx, y=cy, kaynak="nozul etiketi", guven=0.6,
                                alanlar={"bolge": "Nozul-Gövde", "nozul": ad}))
            adaylar.append(dict(x=cx + d, y=cy + d, kaynak="nozul etiketi", guven=0.5,
                                alanlar={"bolge": "Nozul-Flanş", "nozul": ad}))
            continue
        m = DIKIS_RE.match(tt)
        if m:
            u = m.group(1).upper()
            bolge = "Boyuna" if u.startswith(("L", "BOY")) else "Çevresel"
            adaylar.append(dict(x=cx, y=cy, kaynak="dikiş etiketi", guven=0.7,
                                alanlar={"bolge": bolge, "nozul": tt}))
    for a in celik_tespit(sv):
        if a["kaynak"] == "çizimdeki no":
            continue
        a["alanlar"].setdefault("bolge", "Ek parça / Destek")
        adaylar.append(a)
    for a in adaylar:
        k = sv.yakin_metin(a["x"], a["y"], KALINLIK_RE, maks=olcek / 5)
        if k:
            a["alanlar"].setdefault("et", k)
    return adaylar


# ---------------------------------------------------------------- ana giriş
ETIKET_RE = re.compile(r"^(FW|BW|SW|W|K)\s?-?\s?(\d{1,4})$", re.I)


def mevcut_harita(page):
    """PDF'te önceden eklenmiş kaynak haritası açıklamalarını (FreeText callout + ek oklar) okur."""
    doc = page.parent
    H = page.mediabox.height
    mat = page.rotation_matrix

    def nokta(x, y):
        return pymupdf.Point(x, H - y) * mat

    def sayilar(anahtar, xref):
        t, v = doc.xref_get_key(xref, anahtar)
        if t != "array":
            return None
        return [float(x) for x in v.strip("[]").split()]

    cagri = {}
    kaynaklar = []
    for an in page.annots() or []:
        if an.type[1] != "FreeText":
            continue
        metin = (an.info.get("content") or "").replace("\r", "\n")
        nolar = [m for m in (ETIKET_RE.match(x.strip()) for x in metin.split("\n")) if m]
        if not nolar:
            continue
        cl = sayilar("CL", an.xref)
        kutu = an.rect * mat
        merkez = ((kutu.x0 + kutu.x1) / 2, (kutu.y0 + kutu.y1) / 2)
        if cl and len(cl) >= 4:
            uc = nokta(cl[0], cl[1])
        else:
            uc = pymupdf.Point(merkez)
        if doc.xref_get_key(an.xref, "RD")[0] == "array":
            rd = sayilar("RD", an.xref)
            # RD: kutu ile açıklama dikdörtgeni arası boşluklar (sol, alt, sağ, üst) — PDF y yukarı
            r = an.rect
            ic = pymupdf.Rect(r.x0 + rd[0], r.y0 + rd[3], r.x1 - rd[2], r.y1 - rd[1]) * mat
            merkez = ((ic.x0 + ic.x1) / 2, (ic.y0 + ic.y1) / 2)
        grup = []
        for m in nolar:
            sinif = m.group(1).upper()
            k = dict(x=uc.x, y=uc.y, dx=merkez[0] - uc.x, dy=merkez[1] - uc.y,
                     no=f"{sinif}{m.group(2)}", sinif=sinif if sinif in ("FW", "BW") else None,
                     kaynak="mevcut haritadan", guven=1.0, alanlar={})
            kaynaklar.append(k)
            grup.append(k)
        wm = doc.xref_get_key(an.xref, "WMCallout")
        if wm[0] != "null":
            cagri[wm[1]] = grup
    for an in page.annots() or []:
        if an.type[1] != "Line":
            continue
        wm = doc.xref_get_key(an.xref, "WMCallout")
        if wm[0] == "null" or wm[1] not in cagri:
            continue
        L = sayilar("L", an.xref)
        if L:
            p = nokta(L[0], L[1])
            cagri[wm[1]][0].setdefault("ekuclar", []).append([p.x, p.y])
    return kaynaklar


def _parca_ata(kaynaklar, balonlar, olcek):
    """Kaynak ucuna en yakın poz balonu oklarından birleşen parçaları önerir."""
    hedefler = [(b["uc"] or (b["x"], b["y"]), b["poz"]) for b in balonlar]
    R = olcek / 18
    for k in kaynaklar:
        if k.get("alanlar", {}).get("parca"):
            continue
        yakin = sorted(((math.hypot(t[0] - k["x"], t[1] - k["y"]), p) for t, p in hedefler), key=lambda x: x[0])
        secilen = []
        for d, p in yakin:
            if d > R:
                break
            if p not in secilen:
                secilen.append(p)
            if len(secilen) == 2:
                break
        if secilen:
            k.setdefault("alanlar", {})["parca"] = " + ".join(f"Poz {p}" for p in secilen)


def tespit_et(pdf_yolu, tur, uc_noktalari=True, dosya_adlari=None, ilerleme=None):
    """Dönen: (kaynaklar, genel bilgi, sayfa bilgileri).
    ilerleme(i, n, dosya_adi): her sayfadan önce çağrılır. Bir sayfada hata olursa o sayfa atlanır
    ve sayfa bilgisine 'hata' yazılır; diğer sayfalar işlenmeye devam eder."""
    import bom as bommod
    from yerlesim import etiketleri_yerlestir

    doc = pymupdf.open(pdf_yolu)
    bilgi = genel_bilgi(doc)
    kaynaklar = []
    sayfa_bilgi = []
    n = len(doc)
    for i, page in enumerate(doc):
        ad_ = dosya_adlari[i] if dosya_adlari and i < len(dosya_adlari) else ""
        if ilerleme:
            ilerleme(i, n, ad_)
        sb = {"cizim_no": "", "baslik": "", "bom": {}, "balonlar": [], "dosya": ad_}
        try:
            ad = _sayfa_tespit(page, i, tur, uc_noktalari, sb, bommod, etiketleri_yerlestir)
        except Exception as e:
            import traceback
            traceback.print_exc()
            sb["hata"] = f"{type(e).__name__}: {e}"
            ad = []
        sayfa_bilgi.append(sb)
        kaynaklar.extend(ad)
    doc.close()
    return kaynaklar, bilgi, sayfa_bilgi


# Tipik sembolleri aynı görünüşteki simetrik/tekrarlı birleşimlere de uygula
TIPIK_KOPYA = True
# Ok ucunu en yakın parça birleşim noktasına (iki parçanın kenarlarının buluştuğu yer) taşı
UCU_BIRLESIME_TASI = True


def _kesitte_birlestir(sv, kaynaklar):
    """Bir sembolün uzak okları normalde ayrı birleşimlerdir (ör. iki ayrı nervür). Ama kesit
    görünüşünde üstte ve altta görünen iki uç, parçayı çevreleyen aynı dikiştir: tek numara."""
    from tipik import kesit_gorunusleri
    gorunus, kesitler = kesit_gorunusleri(sv, max(sv.rect.width, sv.rect.height))
    if not kesitler:
        return kaynaklar
    sonuc, grup = [], {}
    for k in kaynaklar:
        s = k.get("_sembol")
        v = gorunus(k["x"], k["y"]) if s is not None else None
        if s is not None and v in kesitler:
            ilk = grup.get((s, v))
            if ilk is not None:
                ilk.setdefault("ekuclar", []).extend([[k["x"], k["y"]]] + k.get("ekuclar", []))
                continue
            grup[(s, v)] = k
        sonuc.append(k)
    return sonuc


def _pozlari_bul(sv, kaynaklar, sb):
    """Balon oklarından, olmazsa parça kalınlık/boy ölçüsünün BOM ile eşleşmesinden poz önerir."""
    if sb["balonlar"]:
        _parca_ata(kaynaklar, sb["balonlar"], max(sv.rect.width, sv.rect.height))
    if sb.get("bom"):
        from parca import parcalari_ata
        from tipik import gorunus_haritasi
        gh = gorunus_haritasi(sv, max(sv.rect.width, sv.rect.height))
        if gh:
            parcalari_ata(sv, kaynaklar, sb["bom"], *gh)


def _adede_gore_sinirla(asillar, kopyalar, bom):
    """İmalat mantığı: bir sembolün gösterdiği birleşim, parçası kaç adetse en çok o kadar yerde
    tekrar eder. Sembolün kendi okları da sayılır. Örn. 2 adet nervür ve iki oklu tek sembol:
    iki kaynak zaten var, kopya eklenmez."""
    if not bom:
        bom = {}

    def adet(k):
        al = k.get("alanlar", {})
        pozlar = re.findall(r"Poz\s?(\w+)", (al.get("parca") or "") + " " + (al.get("_parca_aday") or ""))
        adetler = [bom[p].get("adet_n", 1) for p in pozlar if p in bom and bom[p].get("kaynakli")]
        if adetler:
            return max(adetler)
        return max((b.get("adet_n", 1) for b in bom.values() if b.get("kaynakli")), default=4)

    toplam_parca = sum(b.get("adet_n", 1) for b in bom.values() if b.get("kaynakli"))
    toplam = [len(asillar)]

    def _belirsiz1(k):
        aday = (k.get("alanlar", {}).get("_parca_aday") or "")
        return aday.count("Poz") >= 3

    # Pozlar ölçüyle ayırt edilemedi (ör. aynı kalınlıkta 8 sac): birleşim başka parça
    # çiftlerinde de tekrar edebilir; sınır parça sayısıdır (kapalı çerçevede birleşim = parça).
    # Aynı sembolün bir okunda belirsizlik varsa sembolün hepsi belirsiz sayılır.
    belirsiz_semboller = {k.get("_sembol") for k in asillar if _belirsiz1(k) and k.get("_sembol") is not None}

    def belirsiz(k):
        return _belirsiz1(k) or k.get("_sembol") in belirsiz_semboller

    sayac = {}
    for k in asillar:
        s = k.get("_sembol")
        if s is not None:
            sayac[s] = sayac.get(s, 0) + 1 + len(k.get("ekuclar", []))
    kalan = []
    for k in sorted(kopyalar, key=lambda k: -k.get("_skor", 0)):
        asil = k.get("_asil") or {}
        s = asil.get("_sembol", id(asil))
        n = sayac.get(s, 1)
        uclar = [(k["x"], k["y"])] + [tuple(u) for u in k.get("ekuclar", [])]
        if any(math.hypot(u[0] - v[0], u[1] - v[1]) < 12 for u in uclar
               for c in kalan for v in [(c["x"], c["y"])] + [tuple(w) for w in c.get("ekuclar", [])]):
            continue  # başka sembolün kopyası zaten burada
        ek = 1 + len(k.get("ekuclar", []))
        if n + ek <= adet(asil) or (belirsiz(asil) and toplam[0] + 1 <= toplam_parca):
            sayac[s] = n + ek
            toplam[0] += 1
            k.pop("_skor", None)
            kalan.append(k)
    return kalan


def _sayfa_tespit(page, i, tur, uc_noktalari, sb, bommod, etiketleri_yerlestir):
    ad_ = sb["dosya"]
    if True:
        sv = SayfaVeri(page)
        try:
            sb["cizim_no"] = bommod.cizim_no(page, ad_)
            sb["baslik"] = bommod.baslik(page)
            sb["bom"] = bommod.bom_oku(page)
            sb["balonlar"] = bommod.balonlar(sv, set(sb["bom"])) if sb["bom"] else []
        except Exception as e:  # BOM okunamazsa tespit yine çalışsın
            sb["bom_hata"] = str(e)

        mevcut = mevcut_harita(page)
        if mevcut:
            ad = mevcut
        elif tur == "celik":
            from makine import makine_tespit
            ad = makine_tespit(sv)
            if UCU_BIRLESIME_TASI:
                from birlesim import uclari_birlesime_tasi
                uclari_birlesime_tasi(sv, ad, max(sv.rect.width, sv.rect.height))
        elif tur == "tank":
            ad = tank_tespit(sv)
        else:
            ad = boru_tespit(sv, uc_noktalari)
        if not mevcut:
            esik = 1.0 if tur == "celik" else max(sv.rect.width, sv.rect.height) / 300
            temiz = []
            for a in sorted(ad, key=lambda a: -a.get("guven", 0)):
                if all(math.hypot(a["x"] - b["x"], a["y"] - b["y"]) > esik for b in temiz):
                    temiz.append(a)
            if tur == "celik":
                temiz = _kesitte_birlestir(sv, temiz)
                _pozlari_bul(sv, temiz, sb)
            if tur == "celik" and TIPIK_KOPYA:
                from tipik import tipik_kopyalar
                kopyalar = tipik_kopyalar(sv, temiz, max(sv.rect.width, sv.rect.height))
                temiz += _adede_gore_sinirla(temiz, kopyalar, sb.get("bom") or {})
            etiketleri_yerlestir(sv, temiz)
            ad = temiz
        elif sb["balonlar"]:
            _parca_ata(ad, sb["balonlar"], max(sv.rect.width, sv.rect.height))
        for a in ad:  # tipik kopya aynı parçaların birleşimidir: pozları sembollü kaynaktan al
            asil = a.get("_asil")
            if asil is not None and asil.get("alanlar", {}).get("parca"):
                a.setdefault("alanlar", {})["parca"] = asil["alanlar"]["parca"]
        for a in ad:
            a["sayfa"] = i
            a.setdefault("alanlar", {})
        return ad


def numarala(kaynaklar, onek="W", saha_onek="FW", baslangic=1, ayri_saha=False, sira="konum", basamak=0,
             satir=40.0, sayfa_basina=False):
    """Kaynakları sayfa → yukarıdan aşağı → soldan sağa sıralayıp numaralar.
    'sinif' alanı olan kaynaklar (FW/BW) kendi önekleriyle ayrı ayrı numaralanır."""
    if sira == "konum":
        kaynaklar.sort(key=lambda k: (k["sayfa"], round(k["y"] / satir), k["x"]))
    sayac = {}
    onceki_sayfa = None
    for k in kaynaklar:
        if sayfa_basina and k["sayfa"] != onceki_sayfa:
            sayac = {}
            onceki_sayfa = k["sayfa"]
        if k.get("sinif"):
            on = k["sinif"]
        elif k.get("saha") and ayri_saha:
            on = saha_onek
        else:
            on = onek
        n = sayac.get(on, baslangic)
        k["no"] = f"{on}{str(n).zfill(basamak)}"
        sayac[on] = n + 1
    return kaynaklar
