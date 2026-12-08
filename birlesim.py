"""Kaynak sembolünün ok ucunu gerçek birleşim noktasına taşıma.

Sembolün oku birleşimin yakınına çizilir ama çoğu zaman tam köşeye değmez (parçanın kenarına
ya da kesit taramasının içine düşer). Kaynak numarası ise iki parçanın birleştiği yeri
göstermelidir. Bu yüzden ok ucunun çevresinde parça kenarlarının (kalın çizgilerin) birleştiği
noktaları (T veya L birleşimi) arar, ucu en yakınına taşırız.
"""
import math
from collections import defaultdict


def _nokta_dogru(p, a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]
    L = dx * dx + dy * dy
    if L < 1e-9:
        return math.hypot(p[0] - a[0], p[1] - a[1])
    t = max(0.0, min(1.0, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / L))
    return math.hypot(p[0] - a[0] - t * dx, p[1] - a[1] - t * dy)


class Birlesimler:
    def __init__(self, segler, hucre=10.0):
        self.segler = [s for s in segler if math.dist(*s) > 1.0]
        self.h = hucre
        self.g = defaultdict(list)
        for i, (a, b) in enumerate(self.segler):
            for cx in range(int(min(a[0], b[0]) // hucre), int(max(a[0], b[0]) // hucre) + 1):
                for cy in range(int(min(a[1], b[1]) // hucre), int(max(a[1], b[1]) // hucre) + 1):
                    self.g[(cx, cy)].append(i)
        # birleşim noktaları: bir çizginin ucu, farklı doğrultudaki başka bir çizginin üstünde
        self.noktalar = []  # (x, y, {çizgi indeksleri})
        # Tek parçanın köşesi (iki kenarın uçları buluşur) birleşim değildir. Birleşim: bir kenar
        # başka bir kenarın ortasında biter (T) ya da 3+ kenar aynı noktada buluşur.
        for i, (a, b) in enumerate(self.segler):
            for p in (a, b):
                ilgili = {i}
                t_birlesim = False
                for j in self._yakin(p, 1.0):
                    if j == i:
                        continue
                    c, d = self.segler[j]
                    if _nokta_dogru(p, c, d) < 0.8 and _aci(a, b, c, d) > 20:
                        ilgili.add(j)
                        if min(math.dist(p, c), math.dist(p, d)) > 1.5:
                            t_birlesim = True  # p, j'nin ortasında
                if t_birlesim or len(ilgili) >= 3:
                    self.noktalar.append((p[0], p[1], ilgili))
        self.ng = defaultdict(list)
        for k, (x, y, _) in enumerate(self.noktalar):
            self.ng[(int(x // hucre), int(y // hucre))].append(k)

    def _yakin(self, p, r):
        s = set()
        h = self.h
        for cx in range(int((p[0] - r) // h), int((p[0] + r) // h) + 1):
            for cy in range(int((p[1] - r) // h), int((p[1] + r) // h) + 1):
                s.update(self.g.get((cx, cy), ()))
        return s

    def yaslan(self, uc, R):
        """Ok ucunu en yakın birleşim noktasına taşır; yoksa aynen döndürür.
        Uç bir parça kenarının üstündeyse önce o kenar üzerindeki birleşimlere bakılır."""
        h = self.h
        adaylar = []
        for cx in range(int((uc[0] - R) // h), int((uc[0] + R) // h) + 1):
            for cy in range(int((uc[1] - R) // h), int((uc[1] + R) // h) + 1):
                for k in self.ng.get((cx, cy), ()):
                    x, y, ilgili = self.noktalar[k]
                    d = math.hypot(x - uc[0], y - uc[1])
                    if d <= R:
                        adaylar.append((d, x, y, ilgili))
        if not adaylar:
            return uc
        uzerinde = {i for i in self._yakin(uc, 1.5) if _nokta_dogru(uc, *self.segler[i]) < 1.2}
        if uzerinde:
            # uç zaten bir parça kenarında: yalnız o kenar üzerindeki birleşime kayabilir
            adaylar = [a for a in adaylar if a[3] & uzerinde]
            if not adaylar:
                return uc
        d, x, y, _ = min(adaylar)
        return (x, y)


def _aci(a, b, c, d):
    a1 = math.atan2(b[1] - a[1], b[0] - a[0])
    a2 = math.atan2(d[1] - c[1], d[0] - c[0])
    f = abs(math.degrees(a1 - a2)) % 180
    return min(f, 180 - f)


def uclari_birlesime_tasi(sv, kaynaklar, olcek):
    from tipik import gorunus_haritasi
    gh = gorunus_haritasi(sv, olcek)
    if not gh:
        return
    b = Birlesimler(gh[0])
    R = olcek / 150
    for k in kaynaklar:
        if not k.get("kaynak", "").startswith("kaynak sembolü (ok ucu)"):
            continue
        k["x"], k["y"] = b.yaslan((k["x"], k["y"]), R)
        if k.get("ekuclar"):
            k["ekuclar"] = [list(b.yaslan(tuple(u), R)) for u in k["ekuclar"]]
