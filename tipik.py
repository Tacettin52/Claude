"""Tipik kaynakların kopyalarını bulma.

Çizimde kaynak sembolü çoğu zaman yalnız bir yerde gösterilir ("tipik"); aynı parça aynı görünüşte
simetrik olarak 2-4 kez tekrar eder (ör. çerçevenin dört köşesindeki kulaklar). İmalatçı gözüyle:
aynı birleşim başka yerde de varsa orası da kaynaklanır.

Yöntem: sembolün ok ucunun çevresindeki parça çizgileri (kalın çizgiler; ölçü ve yardımcı çizgiler
değil) bir şablon olarak alınır. Aynı görünüşte bu şablonun öteleme, ayna ve 90° döndürme
(8 simetri) ile tekrar ettiği yerler aranır. Şablon her yerde bulunabilecek kadar sıradansa
(ör. düz bir kenar) kopya aranmaz.
"""
import math
import re
from collections import defaultdict

# 2x2 dönüşümler: 4 döndürme x ayna
DONUSUMLER = [
    (1, 0, 0, 1), (0, -1, 1, 0), (-1, 0, 0, -1), (0, 1, -1, 0),
    (-1, 0, 0, 1), (1, 0, 0, -1), (0, 1, 1, 0), (0, -1, -1, 0),
]


def _uygula(m, x, y):
    return m[0] * x + m[1] * y, m[2] * x + m[3] * y


class KalinIzgara:
    """Kalın (parça kenarı) çizgileri için hızlı 'bu noktada çizgi var mı' sorgusu.
    Çizgiler tol boyutlu hücrelere taranır; sorgu tek bir küme aramasıdır."""

    def __init__(self, segler, hucre=6.0, tol=0.8):
        self.h = hucre
        self.segler = segler
        self.g = defaultdict(list)
        self.t = tol
        self.dolu = set()
        for i, (a, b) in enumerate(segler):
            x0, x1 = sorted((a[0], b[0]))
            y0, y1 = sorted((a[1], b[1]))
            for cx in range(int(x0 // hucre), int(x1 // hucre) + 1):
                for cy in range(int(y0 // hucre), int(y1 // hucre) + 1):
                    self.g[(cx, cy)].append(i)
            L = math.dist(a, b)
            n = max(1, int(L / tol))
            for k in range(n + 1):
                x = a[0] + (b[0] - a[0]) * k / n
                y = a[1] + (b[1] - a[1]) * k / n
                cx, cy = int(x // tol), int(y // tol)
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        self.dolu.add((cx + dx, cy + dy))

    def var(self, x, y, tol=None):
        return (int(x // self.t), int(y // self.t)) in self.dolu


class NoktaIzgara:
    """Çizgi uç noktaları için tek aramalık 'burada uç var mı' sorgusu."""

    def __init__(self, noktalar, tol):
        self.tol = tol
        self.dolu = set()
        for p in noktalar:
            cx, cy = int(p[0] // tol), int(p[1] // tol)
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    self.dolu.add((cx + dx, cy + dy))

    def var(self, x, y):
        return (int(x // self.tol), int(y // self.tol)) in self.dolu


def _nokta_dogru(x, y, a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]
    L = dx * dx + dy * dy
    if L < 1e-9:
        return math.hypot(x - a[0], y - a[1])
    t = max(0.0, min(1.0, ((x - a[0]) * dx + (y - a[1]) * dy) / L))
    return math.hypot(x - a[0] - t * dx, y - a[1] - t * dy)


def _kalin_esik(segmentler):
    """Parça kenarı sayılacak çizgi kalınlığı: uzunlukça baskın kalın sınıfın ~%70'i."""
    top = defaultdict(float)
    for a, b, w in segmentler:
        top[round(w or 0, 2)] += math.dist(a, b)
    toplam = sum(top.values()) or 1
    onemli = [w for w, L in top.items() if L / toplam > 0.15 and w > 0]
    if len(onemli) < 2:
        return None  # tek kalınlıkta çizilmiş: parça kenarını ayıramayız
    return max(onemli) * 0.7


def _gorunusler(segler, hucre):
    """Kalın çizgileri birbirine yakınlığa göre gruplayıp görünüş (view) numarası verir."""
    hucreler = {}
    for a, b in segler:
        L = math.dist(a, b)
        n = max(1, int(L / (hucre * 0.5)))
        for k in range(n + 1):
            t = k / n
            hucreler[(int((a[0] + t * (b[0] - a[0])) // hucre), int((a[1] + t * (b[1] - a[1])) // hucre))] = None
    ata = {}
    no = 0
    for c in hucreler:
        if c in ata:
            continue
        yigin = [c]
        ata[c] = no
        while yigin:
            x, y = yigin.pop()
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    k = (x + dx, y + dy)
                    if k in hucreler and k not in ata:
                        ata[k] = no
                        yigin.append(k)
        no += 1
    return ata


def gorunus_haritasi(sv, olcek):
    """Kalın çizgiler, nokta→görünüş no işlevi ve görünüş kutuları. Kalınlık ayrılamazsa None."""
    esik = _kalin_esik(sv.segmentler)
    if esik is None:
        return None
    segler = [((a.x, a.y), (b.x, b.y)) for a, b, w in sv.segmentler
              if (w or 0) >= esik and 0.3 < math.dist(a, b) < olcek * 0.45]
    h = olcek / 150
    gor = _gorunusler(segler, h)

    def gorunus(x, y):
        c = (int(x // h), int(y // h))
        for dx in (0, -1, 1):
            for dy in (0, -1, 1):
                v = gor.get((c[0] + dx, c[1] + dy))
                if v is not None:
                    return v
        return None

    kutular = {}
    for (cx, cy), v in gor.items():
        b = kutular.get(v)
        x0, y0, x1, y1 = cx * h, cy * h, (cx + 1) * h, (cy + 1) * h
        kutular[v] = (x0, y0, x1, y1) if b is None else (min(b[0], x0), min(b[1], y0), max(b[2], x1), max(b[3], y1))
    return segler, gorunus, kutular


def tipik_kopyalar(sv, kaynaklar, olcek):
    """kaynaklar: bu sayfada sembolden bulunmuş kaynaklar. Kopya kaynak sözlüklerini döndürür."""
    esik = _kalin_esik(sv.segmentler)
    if esik is None:
        return []
    segler = [((a.x, a.y), (b.x, b.y)) for a, b, w in sv.segmentler
              if (w or 0) >= esik and math.dist(a, b) > 0.3]
    # çizim çerçevesi / başlık bloğu çizgileri çok uzundur; görünüşleri birbirine bağlamasın
    segler = [s for s in segler if math.dist(*s) < olcek * 0.45]
    if len(segler) < 20:
        return []
    tol = max(0.6, olcek / 2500)
    iz = KalinIzgara(segler, tol=tol)
    ghucre = olcek / 150
    gor = _gorunusler(segler, ghucre)

    def gorunus(x, y):
        c = (int(x // ghucre), int(y // ghucre))
        for dx in (0, -1, 1):
            for dy in (0, -1, 1):
                v = gor.get((c[0] + dx, c[1] + dy))
                if v is not None:
                    return v
        return None

    # görünüş -> o görünüşteki çizgi uç noktaları (aday dayanak noktaları)
    uc_noktalari = defaultdict(list)
    for a, b in segler:
        for p in (a, b):
            v = gorunus(*p)
            if v is not None:
                uc_noktalari[v].append(p)
    for v in uc_noktalari:  # tekrar eden uçları ayıkla
        uc_noktalari[v] = list({(round(x, 1), round(y, 1)) for x, y in uc_noktalari[v]})

    uc_iz = NoktaIzgara([p for v in uc_noktalari for p in uc_noktalari[v]], tol=max(1.5, olcek / 800))
    R1, R2, R3 = olcek / 100, olcek / 70, olcek / 50   # A1 paftada ~24 / 34 / 48 pt
    ESIK1, ESIK2, ESIK3 = 0.88, 0.80, 0.75  # 5 örnek haritada en iyi isabet/yanlış dengesi
    var_olan = [(k["x"], k["y"]) for k in kaynaklar] + [tuple(u) for k in kaynaklar for u in k.get("ekuclar", [])]
    yeni = []

    def ornekle(T, R):
        o = []
        for i in _yakin_segler(iz, T, R):
            a, b = segler[i]
            n = max(1, int(math.dist(a, b) / 1.5))
            for j in range(n + 1):
                x = a[0] + (b[0] - a[0]) * j / n
                y = a[1] + (b[1] - a[1]) * j / n
                if math.hypot(x - T[0], y - T[1]) <= R:
                    o.append((x - T[0], y - T[1]))
        adim = max(1, len(o) // 12)
        return o[::adim] + [p for j, p in enumerate(o) if j % adim]  # seyrek-önce sıra

    kesitler = _kesit_gorunusleri(sv, gor, ghucre)
    kayitlar = []

    for k in kaynaklar:
        if not k.get("kaynak", "").startswith("kaynak sembolü (ok ucu)"):
            continue
        T = (k["x"], k["y"])
        v = gorunus(*T)
        if v is None or v in kesitler:
            continue  # kesitte simetrik görünen iki uç çoğu zaman aynı çevresel dikiştir
        # Şablon ayırt edici olmalı; ok ucu düz bir birleşim çizgisinin ortasındaysa (alın kaynağı)
        # çevre büyütülerek denenir.
        for f in (1, 2, 3):
            r1 = R1 * f
            o1 = ornekle(T, r1)
            if len(o1) >= 25 and _cok_yonlu(iz, segler, T, r1) and not _sabit_kaydirma_tutar(iz, o1, T, r1, tol):
                break
        else:
            continue  # şablon her yere uyar (düz kenar): kopya aranmaz
        o2, o3 = ornekle(T, R2 * f), ornekle(T, R3 * f)
        cevre = sorted((p for p in uc_noktalari[v] if math.hypot(p[0] - T[0], p[1] - T[1]) <= r1 * 0.7),
                       key=lambda p: math.hypot(p[0] - T[0], p[1] - T[1]))
        bulunan = []  # (T2, m, skor)
        for m in (DONUSUMLER if cevre else ()):  # uç çevresinde dayanak yoksa yalnız simetri yayılımı
            d1 = [_uygula(m, x, y) for x, y in o1]
            d2 = d3 = None
            for A in cevre[:3]:  # birkaç dayanak noktası: biri kopyada eksik olabilir
                Ad = _uygula(m, A[0] - T[0], A[1] - T[1])
                dek = [_uygula(m, p[0] - A[0], p[1] - A[1]) for p in cevre[:4] if p != A][:2]
                for E in uc_noktalari[v]:
                    if not all(uc_iz.var(E[0] + e[0], E[1] + e[1]) for e in dek):
                        continue
                    T2 = (E[0] - Ad[0], E[1] - Ad[1])
                    if math.hypot(T2[0] - T[0], T2[1] - T[1]) < olcek / 120:
                        continue
                    if any(math.hypot(T2[0] - b[0][0], T2[1] - b[0][1]) < 8 for b in bulunan):
                        continue
                    if not _eslesir(iz, d1, T2, tol, ESIK1):
                        continue
                    if d2 is None:
                        d2 = [_uygula(m, x, y) for x, y in o2]
                        d3 = [_uygula(m, x, y) for x, y in o3]
                    if _eslesir(iz, d2, T2, tol, ESIK2) and _eslesir(iz, d3, T2, tol, ESIK3):
                        bulunan.append((T2, m, _oran(iz, d1, T2) + _oran(iz, d2, T2) + _oran(iz, d3, T2)))
        kayitlar.append(dict(k=k, T=T, v=v, o=(o1, o2, o3), bulunan=bulunan))

    # Görünüş simetrisini yay: bir sembolün kopyası, görünüşün tamamına uyan bir simetriyle
    # (ör. yatay eksene göre ayna) bulunduysa, aynı simetri o görünüşteki diğer sembollere de denenir.
    # Çizgi parçalanması farklı olsa bile (uç noktalar tutmasa da) kopya böylece bulunur.
    simetriler = []
    for r in kayitlar:
        for T2, m, skor in r["bulunan"]:
            if skor >= 2.9:
                Mt = _uygula(m, *r["T"])
                c = (T2[0] - Mt[0], T2[1] - Mt[1])
                if not any(s_[0] == r["v"] and s_[1] == m and math.hypot(c[0] - s_[2][0], c[1] - s_[2][1]) < 3
                           for s_ in simetriler):
                    simetriler.append((r["v"], m, c))
    for r in kayitlar:
        o1, o2, o3 = r["o"]
        for v, m, c in simetriler:
            if v != r["v"]:
                continue
            Mt = _uygula(m, *r["T"])
            hedef = (Mt[0] + c[0], Mt[1] + c[1])
            if math.hypot(hedef[0] - r["T"][0], hedef[1] - r["T"][1]) < olcek / 120:
                continue
            if any(math.hypot(hedef[0] - b[0][0], hedef[1] - b[0][1]) < 8 for b in r["bulunan"]):
                continue
            d = [[_uygula(m, x, y) for x, y in o] for o in (o1, o2, o3)]
            en = None
            for dx in (0, -1, 1, -2, 2):
                for dy in (0, -1, 1, -2, 2):
                    T2 = (hedef[0] + dx * 0.75, hedef[1] + dy * 0.75)
                    if (_eslesir(iz, d[0], T2, tol, ESIK1) and _eslesir(iz, d[1], T2, tol, ESIK2)
                            and _eslesir(iz, d[2], T2, tol, ESIK3)):
                        sk = sum(_oran(iz, dd, T2) for dd in d)
                        if en is None or sk > en[2]:
                            en = (T2, m, sk)
            if en:
                r["bulunan"].append(en)

    for r in kayitlar:
        k, v, bulunan = r["k"], r["v"], r["bulunan"]
        gruplar = []  # birbirine çok yakın kopyalar tek numara, çok oklu
        for T2, m, skor in bulunan:
            if any(math.hypot(T2[0] - p[0], T2[1] - p[1]) < 12 for p in var_olan):
                continue
            if gorunus(*T2) != v:
                continue
            for g in gruplar:
                if math.hypot(T2[0] - g["x"], T2[1] - g["y"]) < R2:
                    g.setdefault("ekuclar", []).append([T2[0], T2[1]])
                    break
            else:
                gruplar.append(dict(x=T2[0], y=T2[1], sinif=k.get("sinif", "FW"), guven=0.5, _asil=k,
                                    kaynak="tipik kopya (aynı birleşim simetrik/tekrar ediyor)", _skor=skor,
                                    alanlar={a: b for a, b in k.get("alanlar", {}).items()
                                             if a in ("tip", "olcu", "uzunluk")}))
            pass  # kopyalar arası çakışma, adet sınırından sonra ayıklanır (tespit._adede_gore_sinirla)
        yeni += gruplar
    return yeni


KESIT_RE = re.compile(r"^\s*([A-Z]{1,2})\s*[-–]\s*\1\b")


def _kesit_gorunusleri(sv, gor, h):
    """'A-A' gibi kesit etiketinin hemen altındaki görünüşler (kesit görünüşleri)."""
    kutular = {}
    for (cx, cy), v in gor.items():
        b = kutular.get(v)
        x0, y0, x1, y1 = cx * h, cy * h, (cx + 1) * h, (cy + 1) * h
        kutular[v] = (x0, y0, x1, y1) if b is None else (min(b[0], x0), min(b[1], y0), max(b[2], x1), max(b[3], y1))
    sonuc = set()
    for x0, y0, x1, y1, t in sv.satirlar:
        if not KESIT_RE.match(t):
            continue
        ex, ey = (x0 + x1) / 2, y1
        en, en_d = None, 1e9
        for v, (bx0, by0, bx1, by1) in kutular.items():
            if bx1 - bx0 < h * 3:
                continue
            if bx0 - 40 <= ex <= bx1 + 40 and ey <= by1:
                d = max(0.0, by0 - ey)
                if d < en_d and d < 200:
                    en, en_d = v, d
        if en is not None:
            sonuc.add(en)
    # taralı (kesit) görünüşler: aynı eğimde çok sayıda ince paralel çizgi
    esik = _kalin_esik(sv.segmentler) or 99.0
    taramalar = {}
    for a, b, w in sv.segmentler:
        if (w or 0) >= esik:
            continue
        dx, dy = b.x - a.x, b.y - a.y
        L = math.hypot(dx, dy)
        if L < 2 or L > h * 25:
            continue
        aci = math.degrees(math.atan2(dy, dx)) % 180
        if not (25 <= aci <= 65 or 115 <= aci <= 155):
            continue
        for p in (a, b):
            c = (int(p.x // h), int(p.y // h))
            v = None
            for ddx in (0, -1, 1):
                for ddy in (0, -1, 1):
                    v = gor.get((c[0] + ddx, c[1] + ddy))
                    if v is not None:
                        break
                if v is not None:
                    break
            if v is not None:
                taramalar.setdefault(v, {}).setdefault(round(aci / 3), 0)
                taramalar[v][round(aci / 3)] += 1
                break
    for v, acilar in taramalar.items():
        if max(acilar.values()) >= 10:
            sonuc.add(v)
    return sonuc


def kesit_gorunusleri(sv, olcek):
    """(gorunus işlevi, kesit görünüş numaraları) — kesit/taralı görünüşleri bulur."""
    gh = gorunus_haritasi(sv, olcek)
    if not gh:
        return None, set()
    segler, gorunus, kutular = gh
    h = olcek / 150
    gor = _gorunusler(segler, h)
    return gorunus, _kesit_gorunusleri(sv, gor, h)


def _yakin_segler(iz, T, R):
    h = iz.h
    s = set()
    for cx in range(int((T[0] - R) // h), int((T[0] + R) // h) + 1):
        for cy in range(int((T[1] - R) // h), int((T[1] + R) // h) + 1):
            s.update(iz.g.get((cx, cy), ()))
    return [i for i in s if _nokta_dogru(T[0], T[1], *iz.segler[i]) <= R]


def _cok_yonlu(iz, segler, T, R):
    acilar = set()
    for i in _yakin_segler(iz, T, R):
        a, b = segler[i]
        if math.dist(a, b) < R * 0.1:
            continue
        acilar.add(round(math.degrees(math.atan2(b[1] - a[1], b[0] - a[0])) % 180 / 15) % 12)
    return len(acilar) >= 2


def _eslesir(iz, ornek, T2, tol, oran=0.92):
    izin = int(len(ornek) * (1 - oran))
    kacan = 0
    t = iz.t
    dolu = iz.dolu
    tx, ty = T2
    # hızlı ön eleme: seyrek ilk 16 noktada 3'ten fazla kaçırma varsa gerçek kopya değildir
    on = 0
    for x, y in ornek[:16]:
        if (int((tx + x) // t), int((ty + y) // t)) not in dolu:
            on += 1
            if on > 3:
                return False
    for x, y in ornek:  # örnekler seyrek-önce sıralıdır: uyuşmayan aday hızla elenir
        if (int((tx + x) // t), int((ty + y) // t)) not in dolu:
            kacan += 1
            if kacan > izin:
                return False
    return True


def _oran(iz, ornek, T2):
    t, dolu = iz.t, iz.dolu
    return sum((int((T2[0] + x) // t), int((T2[1] + y) // t)) in dolu for x, y in ornek) / max(1, len(ornek))


def _sabit_kaydirma_tutar(iz, ornek, T, R, tol):
    for ang in range(0, 360, 45):
        d = R * 0.35
        T2 = (T[0] + d * math.cos(math.radians(ang)), T[1] + d * math.sin(math.radians(ang)))
        if _eslesir(iz, ornek, T2, tol, 0.95):
            return True
    return False
