"""Çelik konstrüksiyon / makine ekipman çizimleri için kaynak sembolü izleme.

ISO 2553 / EN 22553 kaynak sembolü yapısı:
    a5 ◺ (ölçü + sembol) ───── referans çizgisi ──── ○ (çevresel) ──→ ok, kaynağın yeri
Her referans çizgisi = 1 kaynak (FWxxx). Okun ucu(lar)ı = kaynağın çizimdeki yeri.
"""
import math
import re

import pymupdf

OLCU_RE = re.compile(r"^(a|z|s)\s?=?\s?(\d{1,2}(?:[.,]\d)?)$")  # küçük harf: A0 kağıt boyutu vb. karışmasın
UZUNLUK_RE = re.compile(r"^(\d{1,4})\s?\((\d{1,4})\)$|^(\d{1,2})\s?[xX×]\s?(\d{2,5})$")


class Izgara:
    """Çizgi parçalarını hızlı arama için hücrelere böler."""

    def __init__(self, segmentler, hucre=40.0):
        self.h = hucre
        self.d = {}
        for i, s in enumerate(segmentler):
            p1, p2 = s[0], s[1]
            for gx in range(int(min(p1.x, p2.x) // hucre), int(max(p1.x, p2.x) // hucre) + 1):
                for gy in range(int(min(p1.y, p2.y) // hucre), int(max(p1.y, p2.y) // hucre) + 1):
                    self.d.setdefault((gx, gy), []).append(i)

    def yakin(self, x, y, r):
        h = self.h
        sonuc = set()
        for gx in range(int((x - r) // h), int((x + r) // h) + 1):
            for gy in range(int((y - r) // h), int((y + r) // h) + 1):
                sonuc.update(self.d.get((gx, gy), ()))
        return sonuc

    def kutuda(self, r):
        h = self.h
        sonuc = set()
        for gx in range(int(r.x0 // h), int(r.x1 // h) + 1):
            for gy in range(int(r.y0 // h), int(r.y1 // h) + 1):
                sonuc.update(self.d.get((gx, gy), ()))
        return sonuc


def _yatay(s, tol=0.35):
    return abs(s[0].y - s[1].y) <= tol and abs(s[0].x - s[1].x) > tol


def _uzun(s):
    return math.dist(s[0], s[1])


class SembolIzleyici:
    def __init__(self, sv):
        self.sv = sv
        self.seg = [s for s in sv.segmentler if _uzun(s) > 0.2]
        self.iz = Izgara(self.seg)
        self.olcek = max(sv.rect.width, sv.rect.height)
        self.ref_kalinlik = {}
        # dolu ok başları (küçük dolu üçgenler)
        self.ok_baslari = []
        for r, n, path in sv.dolu_sekiller:
            if max(r.width, r.height) < self.olcek / 150 and 2 <= len(path["items"]) <= 4:
                pts = []
                for it in path["items"]:
                    if it[0] == "l":
                        pts += [it[1] * sv.page.rotation_matrix, it[2] * sv.page.rotation_matrix]
                if pts:
                    self.ok_baslari.append((r, pts))
        # Poz balonları (içinde numara olan daire) ve onlardan çıkan işaret çizgileri: bunlar parça
        # gösterir, kaynak oku değildir. Bu çizgiler ok izlemede kullanılmaz, uç balona düşemez.
        self.balonlar = []
        mat = sv.page.rotation_matrix
        sayilar = [((k[0] + k[2]) / 2, (k[1] + k[3]) / 2) for k in sv.kelimeler if re.fullmatch(r"\d{1,3}[a-zA-Z]?", k[4])]
        for path in sv.page_cizimler:
            its = path["items"]
            if len(its) == 4 and all(i[0] == "c" for i in its):
                r = pymupdf.Rect(path["rect"]) * mat
                if 8 < r.width < self.olcek / 40 and abs(r.width - r.height) < 1.5:
                    m = ((r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2)
                    if any(abs(x - m[0]) < r.width * 0.3 and abs(y - m[1]) < r.height * 0.3 for x, y in sayilar):
                        self.balonlar.append((m, r.width / 2))
        self.balon_cizgisi = set()
        self.balon_reddi = set()
        for m, yr in self.balonlar:
            for j in self.iz.yakin(m[0], m[1], yr + 2):
                a, b, _ = self.seg[j]
                if min(abs(math.dist(a, m) - yr), abs(math.dist(b, m) - yr)) < 1.5 and max(math.dist(a, m), math.dist(b, m)) > yr * 1.3:
                    self.balon_cizgisi.add(j)

    def balonda(self, p, pay=3.0):
        return any(math.dist(p, m) <= yr + pay for m, yr in self.balonlar)

    # ---------------------------------------------------------- referans çizgisi
    def referans_bul(self, x0, y0, x1, y1):
        """Bir ölçü yazısının (a5) üstünde/altında durduğu yatay referans çizgisini bulur."""
        h = max(y1 - y0, 4.0)
        aday = []
        for i in self.iz.kutuda(pymupdf.Rect(x0 - h * 3, y0 - h, x1 + h * 3, y1 + h)):
            s = self.seg[i]
            if not _yatay(s):
                continue
            y = s[0].y
            sol, sag = min(s[0].x, s[1].x), max(s[0].x, s[1].x)
            if sag < x0 - h * 0.5 or sol > x1 + h * 2.5:
                continue
            if y1 - h * 0.35 <= y <= y1 + h * 0.6:
                d = abs(y - y1)  # yazı çizginin üstünde
            elif y0 - h * 0.6 <= y <= y0 + h * 0.35:
                d = abs(y - y0)  # yazı çizginin altında (karşı taraf)
            else:
                continue
            aday.append((d, i))
        if not aday:
            return None
        aday.sort()
        ref = self._uzat(aday[0][1])
        self.ref_kalinlik[ref] = self.seg[aday[0][1]][2]
        return ref

    def _uzat(self, i):
        """Aynı yükseklikteki bitişik yatay parçaları birleştirip çizginin tam boyunu bulur."""
        s = self.seg[i]
        y = s[0].y
        sol, sag = min(s[0].x, s[1].x), max(s[0].x, s[1].x)
        degisti = True
        while degisti:
            degisti = False
            for j in self.iz.kutuda(pymupdf.Rect(sol - 3, y - 1, sag + 3, y + 1)):
                t = self.seg[j]
                if not _yatay(t) or abs(t[0].y - y) > 0.4:
                    continue
                a, b = min(t[0].x, t[1].x), max(t[0].x, t[1].x)
                if a < sol - 0.01 and a >= sol - 2.5 - (b - a) and b >= sol - 2.5:
                    sol, degisti = a, True
                if b > sag + 0.01 and b <= sag + 2.5 + (b - a) and a <= sag + 2.5:
                    sag, degisti = b, True
        return (round(sol, 1), round(y, 1), round(sag, 1))

    # ---------------------------------------------------------- ok izleme
    def oklar(self, ref, h):
        """Referans çizgisinin uçlarından çıkan ok çizgilerini izleyip uç noktalarını döndürür."""
        sol, y, sag = ref
        ref_w = self.ref_kalinlik.get(ref, 1.0)
        uclar = []
        for ex in (sol, sag):
            e = pymupdf.Point(ex, y)
            tol = max(2.0, h * 0.45)  # uçta küçük daire (çevresel kaynak) olabilir
            adaylar = []
            for i in self.iz.yakin(e.x, e.y, tol + 1):
                s = self.seg[i]
                if i in self.balon_cizgisi:
                    if min(math.dist(s[0], e), math.dist(s[1], e)) <= tol:
                        self.balon_reddi.add(ref)  # bu çizgi bir poz balonuna gidiyor
                    continue
                if _yatay(s, 0.5) or s[2] > ref_w * 1.3 + 0.05:
                    continue  # ok çizgisi ince olur; kalın parça kenarları değil
                for a, b in ((s[0], s[1]), (s[1], s[0])):
                    if math.dist(a, e) <= tol and _uzun(s) > h * 1.6:
                        adaylar.append((i, a, b))
            # Kuyruk (çatal): çizginin dışına doğru, biri yukarı biri aşağı açılan iki kısa eşit çizgi.
            # Not / işlem bilgisini taşır; ok değildir.
            disari = 1 if ex == sag else -1
            kuyruk = set()
            for i1, a1, b1 in adaylar:
                for i2, a2, b2 in adaylar:
                    if i1 >= i2:
                        continue
                    L1, L2 = math.dist(a1, b1), math.dist(a2, b2)
                    if (max(L1, L2) < h * 4 and abs(L1 - L2) < max(L1, L2) * 0.25
                            and (b1.x - e.x) * disari > 0 and (b2.x - e.x) * disari > 0
                            and (b1.y - e.y) * (b2.y - e.y) < 0):
                        kuyruk |= {i1, i2}
            for i, a, b in adaylar:
                if i in kuyruk:
                    continue
                uc = self._zincir(a, b, h, self.seg[i][2])
                if self.balonda(uc):
                    self.balon_reddi.add(ref)
                    continue  # uç bir poz balonunda: bu bir parça işaret çizgisi
                uclar.append((uc, math.dist(a, b)))
        # aynı uçları tekilleştir
        sonuc = []
        for u, _ in sorted(uclar, key=lambda x: -x[1]):
            if all(math.dist(u, v) > h for v in sonuc):
                sonuc.append(u)
        return sonuc

    def _zincir(self, a, b, h, w, adim=0):
        """a→b çizgisini kırık ok çizgisi ise devam ettirir; ucu ve ok başını döndürür."""
        if adim < 3:
            for i in self.iz.yakin(b.x, b.y, 1.0):
                s = self.seg[i]
                for p, q in ((s[0], s[1]), (s[1], s[0])):
                    if (math.dist(p, b) <= 0.6 and math.dist(q, a) > 0.6 and _uzun(s) > h * 1.2
                            and abs(s[2] - w) < 0.05 and i not in self.balon_cizgisi):
                        # ok başı kenar çizgilerini (kısa) atla
                        v1 = (b.x - a.x, b.y - a.y)
                        v2 = (q.x - p.x, q.y - p.y)
                        cos = (v1[0] * v2[0] + v1[1] * v2[1]) / (math.hypot(*v1) * math.hypot(*v2) or 1)
                        if cos > -0.2:
                            return self._zincir(p, q, h, w, adim + 1)
        # ok başı varsa sivri ucunu al
        en, en_d = b, 0
        for r, pts in self.ok_baslari:
            if r.x0 - 3 <= b.x <= r.x1 + 3 and r.y0 - 3 <= b.y <= r.y1 + 3:
                for p in pts:
                    d = math.dist(p, a)
                    if d > en_d and math.dist(p, b) < h:
                        en, en_d = p, d
        if en_d < math.dist(a, b):
            en = b
        return pymupdf.Point(en)

    # ---------------------------------------------------------- yazısız semboller
    def ucgen_semboller(self):
        """Ölçü yazısı olmayan köşe kaynak sembolleri: referans çizgisine oturan dik üçgenler."""
        sonuc = []
        mat = self.sv.page.rotation_matrix
        for path in self.sv.page_cizimler:
            items = path["items"]
            if not (2 <= len(items) <= 3) or any(it[0] != "l" for it in items):
                continue
            pts = []
            for it in items:
                pts += [it[1] * mat, it[2] * mat]
            r = pymupdf.Rect(pts[0], pts[0])
            for p in pts:
                r |= p
            if not (4 <= r.width <= self.olcek / 80 and 4 <= r.height <= self.olcek / 80):
                continue
            if not (0.6 < r.width / r.height < 1.7):
                continue
            yatay = any(abs(it[1].y - it[2].y) < 0.3 for it in items) or any(abs((it[1] * mat).y - (it[2] * mat).y) < 0.3 for it in items)
            dikey = any(abs((it[1] * mat).x - (it[2] * mat).x) < 0.3 for it in items)
            if yatay and dikey:
                sonuc.append(r)
        return sonuc


    def alin_semboller(self):
        """Alın kaynağı sembolleri: referans çizgisine sivri ucuyla oturan V (iki eğik bacak)
        veya ½V (bir dik, bir eğik bacak). Dönen: [(seg_indeksi, tip, yükseklik)]."""
        # sembol boyu yazı boyuna yakındır; parça üzerindeki küçük V'ler (cıvata, somun) elenir
        yuks = sorted(k[3] - k[1] for k in self.sv.kelimeler if 2 < k[3] - k[1] < 40)
        yazi_h = yuks[len(yuks) // 2] if yuks else self.olcek / 250
        min_h = yazi_h * 0.55
        from tipik import _kalin_esik
        ince = _kalin_esik(self.sv.segmentler) or 99.0  # bacaklar ve referans ince çizgi olmalı
        kisa = [i for i, s in enumerate(self.seg)
                if min_h < _uzun(s) < max(self.olcek / 90, yazi_h * 5) and not _yatay(s, 0.3) and s[2] < ince]
        uc = {}
        for i in kisa:
            s = self.seg[i]
            for p, q in ((s[0], s[1]), (s[1], s[0])):
                uc.setdefault((round(p.x), round(p.y)), []).append((i, p, q))
        sonuc, taraflar = [], {}
        for anahtar, liste in uc.items():
            adaylar = [c for dx in (-1, 0, 1) for dy in (-1, 0, 1)
                       for c in uc.get((anahtar[0] + dx, anahtar[1] + dy), [])]
            for i, V, P in liste:
                for j, V2, Q in adaylar:
                    if j <= i or math.dist(V, V2) > 0.6:
                        continue
                    dyp, dyq = P.y - V.y, Q.y - V.y
                    if dyp * dyq <= 0 or min(abs(dyp), abs(dyq)) < min_h:
                        continue  # iki bacak çizginin aynı tarafında olmalı (ok başı değil)
                    if abs(abs(dyp) - abs(dyq)) > max(abs(dyp), abs(dyq)) * 0.25:
                        continue
                    dikp, dikq = abs(P.x - V.x) < 0.4, abs(Q.x - V.x) < 0.4
                    if dikp and dikq:
                        continue
                    if not (dikp or dikq) and (P.x - V.x) * (Q.x - V.x) >= 0:
                        continue  # V: bacaklar iki yana açılır
                    a1 = math.atan2(abs(dyp), P.x - V.x)
                    a2 = math.atan2(abs(dyq), Q.x - V.x)
                    aci = math.degrees(abs(a1 - a2))
                    if not (30 <= aci <= 120):
                        continue
                    # sivri uç bir yatay referans çizgisinin üstünde olmalı
                    for k in self.iz.yakin(V.x, V.y, 1.0):
                        r = self.seg[k]
                        if (_yatay(r) and abs(r[0].y - V.y) < 0.6 and _uzun(r) > abs(dyp) * 1.5 and r[2] < ince
                                and min(r[0].x, r[1].x) - 0.5 <= V.x <= max(r[0].x, r[1].x) + 0.5):
                            anahtar2 = (k, round(V.x))
                            taraf = 1 if dyp > 0 else -1
                            tip = "Alın (½V)" if (dikp or dikq) else "Alın (V)"
                            onceki = taraflar.get(anahtar2)
                            if onceki is None:
                                taraflar[anahtar2] = (taraf, len(sonuc))
                                sonuc.append((k, tip, abs(dyp)))
                            elif onceki[0] != taraf:  # çizginin iki yanında: çift taraflı (X / K)
                                sonuc[onceki[1]] = (k, "Alın (X)" if tip == "Alın (V)" else "Alın (K)", abs(dyp))
                            break
        return sonuc


def makine_tespit(sv):
    iz = SembolIzleyici(sv)
    semboller = {}  # referans çizgisi -> bilgi

    def ekle(ref, h, olcu=None, uzunluk=None, yazi_kutu=None):
        b = semboller.setdefault(ref, dict(h=h, olculer=[], uzunluk=None, yazi=[]))
        if olcu and olcu not in b["olculer"]:
            b["olculer"].append(olcu)
        if uzunluk and not b["uzunluk"]:
            b["uzunluk"] = uzunluk
        if yazi_kutu:
            b["yazi"].append(yazi_kutu)

    for x0, y0, x1, y1, t in sv.kelimeler:
        m = OLCU_RE.match(t.strip())
        if not m:
            continue
        ref = iz.referans_bul(x0, y0, x1, y1)
        olcu = f"{m.group(1).lower()}{m.group(2)}"
        if ref is None:
            semboller[(round(x0, 1), round(y1, 1), None)] = dict(h=y1 - y0, olculer=[olcu], uzunluk=None,
                                                                   yazi=[(x0, y0, x1, y1)], yalniz=True)
            continue
        # aynı satırdaki uzunluk bilgisi: 100(100) veya 5x200
        uz = None
        for a0, b0, a1, b1, t2 in sv.kelimeler:
            if abs((b0 + b1) / 2 - (y0 + y1) / 2) < (y1 - y0) * 0.4 and x1 < a0 < x1 + (y1 - y0) * 8:
                mu = UZUNLUK_RE.match(t2.strip())
                if mu:
                    uz = t2.strip()
                    break
        ekle(ref, y1 - y0, olcu, uz, (x0, y0, x1, y1))

    # yazısız üçgen semboller: üçgen referans çizgisine oturmalı ve çizginin ucunda ok olmalı
    for r in iz.ucgen_semboller():
        ref = iz.referans_bul(r.x0, r.y0, r.x1, r.y1)
        if not ref or ref in semboller:
            continue
        sol, y, sag = ref
        if (sag - sol) < r.width * 2.5 or min(abs(y - r.y0), abs(y - r.y1)) > 0.6:
            continue
        if iz.oklar(ref, r.height):
            ekle(ref, r.height)

    # alın kaynağı sembolleri (V, ½V): yazı olmasa da aranır; bulunduğu referans BW olur
    alin = {}
    for k, tip, h in iz.alin_semboller():
        ref = iz._uzat(k)
        iz.ref_kalinlik.setdefault(ref, iz.seg[k][2])
        alin.setdefault(ref, tip)
        if ref not in semboller and iz.oklar(ref, h):
            ekle(ref, h)

    adaylar = []
    for ref, b in semboller.items():
        h = b["h"]
        if b.get("yalniz"):
            x0, y0, x1, y1 = b["yazi"][0]
            adaylar.append(dict(x=x0, y=(y0 + y1) / 2, kaynak="kaynak ölçüsü yazısı (ok bulunamadı)", guven=0.4,
                                sinif="FW", alanlar={"tip": "Köşe", "olcu": b["olculer"][0]}))
            continue
        uclar = iz.oklar(ref, h)
        al = {"tip": "Köşe"}
        if b["olculer"]:
            al["olcu"] = " / ".join(b["olculer"]) if len(set(b["olculer"])) > 1 else b["olculer"][0]
            if len(b["olculer"]) > 1:
                al["tip"] = "Köşe (çift taraflı)"
        if b["uzunluk"]:
            al["uzunluk"] = b["uzunluk"]
        sinif = "FW"
        if ref in alin or any(o.startswith("s") for o in b["olculer"]):
            sinif = "BW"  # alın kaynağı: V / ½V sembolü veya s (dikiş kalınlığı) ölçüsü
            al["tip"] = alin.get(ref, "Alın")
        if uclar:
            # Okları birbirine yakın uçlar aynı birleşimdir (tek numara, çok ok). Uzak uçlar ayrı
            # birleşimlerdir (ör. iki ayrı nervür): her biri ayrı numara alır.
            esik = max(sv.rect.width, sv.rect.height) * 0.03
            kumeler = []
            for u in uclar:
                for c in kumeler:
                    if min(math.dist(u, v) for v in c) < esik:
                        c.append(u)
                        break
                else:
                    kumeler.append([u])
            for c in kumeler:
                k = dict(x=c[0].x, y=c[0].y, kaynak="kaynak sembolü (ok ucu)", guven=0.85, sinif=sinif,
                         alanlar=dict(al), _sembol=ref)
                if len(c) > 1:
                    k["ekuclar"] = [[u.x, u.y] for u in c[1:]]
                adaylar.append(k)
        elif ref in iz.balon_reddi:
            continue  # tek "oku" bir poz balonuna gidiyor: kaynak sembolü değil
        else:
            sol, y, sag = ref
            adaylar.append(dict(x=sol, y=y, kaynak="kaynak sembolü (ok bulunamadı)", guven=0.45, sinif=sinif, alanlar=al))
    return adaylar
