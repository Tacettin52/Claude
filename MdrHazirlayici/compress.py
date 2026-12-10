"""Codeware COMPRESS hesap raporu okuyucu.

COMPRESS raporunun ilk sayfalarındaki özet tabloları (Nozzle Schedule, Nozzle Summary, Chamber
Summary, Settings Summary, Radiography Summary, Thickness Summary, Material Summary, Weight Summary,
Hydrostatic Test, Foundation Load Summary) ve bileşen sayfalarındaki "etiket | değer" satırları
düzenli olduğu için doğrudan tablodan okunur. Genel (etiket arayan) çıkarımdan daha güvenilirdir;
bu yüzden COMPRESS raporu bulunduğunda bu değerler önceliklidir.
"""
from __future__ import annotations

import re

import pymupdf

import asme
from model import Nozul, Proje, ayni_deger

OZET_BASLIKLARI = ("Nozzle Schedule", "Nozzle Summary", "Pressure Summary", "Chamber Summary",
                   "Settings Summary", "Radiography Summary", "Thickness Summary", "Material Summary",
                   "Weight Summary", "Hydrostatic Test", "Foundation Load Summary")
TABLOLU = ("Nozzle Schedule", "Nozzle Summary", "Pressure Summary", "Thickness Summary", "Radiography Summary",
           "Material Summary")


def compress_mi(yol: str) -> bool:
    try:
        with pymupdf.open(yol) as d:
            for i in range(min(d.page_count, 30)):
                t = d[i].get_text()
                if "COMPRESS" in t and ("Settings Summary" in t or "Codeware" in t):
                    return True
    except Exception:
        return False
    return False


def _hucre(x) -> str:
    return re.sub(r"\s+", " ", (x or "")).strip()


def _sayi(x: str) -> str:
    """'2,100 ID' -> '2100', '9*' -> '9', '1,800' -> '1800'"""
    m = re.search(r"-?\d[\d,]*(?:\.\d+)?", x or "")
    return m.group(0).replace(",", "") if m else ""


def _malz(x: str) -> str:
    x = _hucre(x)
    m = asme.malzeme_bul(x)
    if m:
        return m[0]
    m = re.fullmatch(r"A\s*-?\s*(\d{2,3})(?:\s*(?:Gr\.?\s*)?([A-Z0-9]+))?", x, re.I)
    if m:   # ASME II-A'da basınç parçası malzemesi SA olarak yazılır (A105 -> SA-105)
        return f"SA-{m.group(1)}" + (f" Gr. {m.group(2)}" if m.group(2) else "")
    return x


def _nps(x: str) -> str:
    m = re.search(r"NPS\s*(\d+(?:\s+\d/\d|-\d/\d|/\d)?)", x or "", re.I)
    return m.group(1).replace(" ", "-") if m else ""


class Okuyucu:
    def __init__(self, yol: str, ilerleme=None):
        self.yol = yol
        self.ilerleme = ilerleme
        self.ad = yol.replace("\\", "/").rsplit("/", 1)[-1]
        self.etiket: dict[str, list[tuple[str, int]]] = {}   # "etiket | değer" (görülme sırasıyla)
        self.bas_metin = ""                                    # ilk sayfaların düz metni
        self.ozet: dict[str, list[int]] = {}               # özet başlığı -> sayfa indeksleri
        self.kafalar: list[dict] = []
        self.tablolar: dict[str, list[tuple[list[list[str]], int]]] = {}
        self.ek_bolum: list[tuple[str, int]] = []         # ikinci hesap bölümlerinin başlangıcı

    def kaynak(self, sayfa: int) -> str:
        return f"hesap (COMPRESS): {self.ad} s.{sayfa + 1}"

    def oku(self):
        with pymupdf.open(self.yol) as d:
            n = d.page_count
            for i, sayfa in enumerate(d):
                bloklar = [b[4] for b in sayfa.get_text("blocks") if b[6] == 0]
                if i < 30:
                    self.bas_metin += "\n".join(bloklar) + "\n"
                if not bloklar:
                    continue
                ilk = _hucre(bloklar[0])
                for bas in OZET_BASLIKLARI:
                    if ilk.startswith(bas):
                        if bas in self.ozet and i - self.ozet[bas][-1] > 1:
                            # aynı raporun arkasına eklenmiş ikinci hesap (ör. serpantin / coil)
                            if not self.ek_bolum or self.ek_bolum[-1][0] != bas:
                                self.ek_bolum.append((bas, i))
                            continue
                        self.ozet.setdefault(bas, []).append(i)
                        if bas in TABLOLU:
                            self._tablolar(sayfa, bas, i)
                # özet sayfasının devamı (başlıksız) da tabloyu sürdürür
                if i > 0 and (i - 1) in [s for k in TABLOLU for s in self.ozet.get(k, [])] and \
                        not any(ilk.startswith(b) for b in OZET_BASLIKLARI) and i < 40:
                    onceki = next(k for k in TABLOLU if (i - 1) in self.ozet.get(k, []))
                    if not any(ilk.startswith(b) for b in ("HYDROSTATIC", "A) Design")):
                        self.ozet[onceki].append(i)
                        self._tablolar(sayfa, onceki, i)
                for b in bloklar:
                    parca = [_hucre(x) for x in b.split("\n") if _hucre(x)]
                    if len(parca) >= 2 and len(parca[0]) < 70:
                        self.etiket.setdefault(parca[0], []).append((" | ".join(parca[1:]), i))
                if re.match(r"(Ellipsoidal|Torispherical|Hemispherical|Flat|Conical)\b.*Head", ilk) and \
                        any(_hucre(b).startswith("Component") for b in bloklar[:4]):
                    self._kafa_sayfasi(ilk, bloklar, i)
                if self.ilerleme and (i % 10 == 0 or i == n - 1):
                    self.ilerleme(i + 1, n)
        return self

    def _tablolar(self, sayfa, bas, i):
        try:
            for t in sayfa.find_tables().tables:
                self.tablolar.setdefault(bas, []).append(([[_hucre(c) for c in r] for r in t.extract()], i))
        except Exception:
            pass

    def _kafa_sayfasi(self, ad, bloklar, i):
        if any(k["ad"] == ad for k in self.kafalar):
            return
        k = {"ad": ad, "sayfa": i}
        for b in bloklar:
            p = [_hucre(x) for x in b.split("\n") if _hucre(x)]
            if len(p) < 2:
                continue
            k.setdefault(p[0], " | ".join(p[1:]))
        self.kafalar.append(k)

    # ---------------------------------------------------------------- yardımcılar
    def deger(self, etiket: str, desen: str = "") -> tuple[str, int]:
        """İlk eşleşen etiketin değeri; desen verilirse değerin o desene uyan ilk görülmesi."""
        adaylar = [v for e, v in self.etiket.items() if e == etiket] + \
            [v for e, v in self.etiket.items() if e != etiket and e.lower().startswith(etiket.lower())]
        for liste in adaylar:
            for v, i in liste:
                if not desen or re.search(desen, v):
                    return v, i
        return "", -1

    def tablo(self, bas: str, ilk_sutun: str) -> list[tuple[list[str], int, list[str]]]:
        """Başlık satırının ilk hücresi ilk_sutun olan tabloların veri satırları (satır, sayfa, başlık)."""
        sonuc = []
        for satirlar, sayfa in self.tablolar.get(bas, []):
            baslik = None
            for r in satirlar:
                if baslik is None:
                    if r and r[0].lower().startswith(ilk_sutun.lower()):
                        baslik = r
                    continue
                if any(r):
                    sonuc.append((r, sayfa, baslik))
            if baslik is None and sonuc and satirlar and len(satirlar[0]) == len(sonuc[-1][2]):
                sonuc += [(r, sayfa, sonuc[-1][2]) for r in satirlar if any(r)]   # devam sayfası
        return sonuc


# ---------------------------------------------------------------- projeye uygula
def uygula(p: Proje, yol: str, ilerleme=None) -> list[str]:
    """COMPRESS raporundaki değerleri projeye yazar. Dönüş: bilgi mesajları."""
    o = Okuyucu(yol, ilerleme).oku()
    mesaj = []
    if not o.ozet:
        return ["COMPRESS özet sayfaları bulunamadı"]
    p.bilgiler["compress"] = True

    def koy(an, v, sayfa, uyar=True):
        v = (v or "").strip()
        if not v:
            return
        eski = p.alanlar[an]
        # aynı hesap raporundan genel (etiket arayan) okumayla gelen değer güvenilmez: sessizce değiştir
        ayni_dosya = eski.kaynak.startswith("hesap") and o.ad in eski.kaynak
        if uyar and eski.deger and not ayni_dosya and not _esdeger(eski.deger, v):
            p.set(an, v, o.kaynak(sayfa), uyari=f"Diğer kaynakta farklı: '{eski.deger}' ({eski.kaynak})")
        else:
            p.set(an, v, o.kaynak(sayfa))
            if ayni_dosya or not eski.kaynak.startswith("çizim"):
                p.alanlar[an].uyari = ""   # genel okumanın eski çelişki notu artık geçersiz

    def bas(x: str) -> str:   # "6.4 kg/cm2 @ 240 °C" -> ("6.4 kg/cm²", "240 °C")
        return re.sub(r"(?i)kgf?/cm2", "kg/cm²", x.strip())

    # --- ayarlar
    m = re.search(r"ASME Section VIII,? Division 1,?\s*(20\d\d)\s*Edition", o.bas_metin)
    if m:
        koy("kod_baski", m.group(1), o.ozet.get("Settings Summary", [0])[0])
    v, s = o.deger("Design for lethal service")
    if v:
        koy("ozel_servis", "Lethal service UW-2(a)" if v.lower().startswith("yes") else "None", s)
    cc = [re.search(r"Code Case\s*(\S+)", e).group(1) for e, x in o.etiket.items()
          if re.match(r"Use Code Case", e) and x[0][0].lower().startswith("yes")]
    if any(e.startswith("Use Code Case") for e in o.etiket):
        koy("code_case", ", ".join(cc) or "None", o.deger("Use Code Case")[1])
    v, s = o.deger("UG-116(e) Radiography")
    if v and v.upper().startswith("RT"):
        p.bilgiler["rt_isareti"] = "RT " + v[2:].strip()
    v, s = o.deger("UG-116(f) Postweld heat treatment")
    if v.lower().startswith("none") or v.lower() == "no":
        koy("isil_islem_sicaklik", "N/A", s)
        koy("isil_islem_sure", "N/A", s)

    # --- basınç / sıcaklık (Chamber Summary)
    v, s = o.deger("MAWP hot & corroded", "@")
    if v:
        a, _, t = v.partition("@")
        koy("mawp_ic", bas(a), s)
        koy("sicaklik_ic", re.sub(r"\s*°\s*C", " °C", t.strip()), s)
    v, s = o.deger("MAEP", "@")
    if v and "@" in v:
        a, _, t = v.partition("@")
        eski = p.alanlar["mawp_dis"]
        maep = asme.basinc_mpa(bas(a))
        if eski.deger.upper() == "FV" and eski.kaynak.startswith("çizim") and maep and maep >= 0.1013:
            # çizimde tam vakum; COMPRESS MAEP tam vakumu karşılıyor -> çizimdeki FV kalır
            eski.kaynak += f" (COMPRESS MAEP {bas(a)} tam vakumu karşılıyor)"
        else:
            koy("mawp_dis", bas(a), s)
        koy("sicaklik_dis", re.sub(r"\s*°\s*C", " °C", t.strip()), s)
    v, s = o.deger("Rated MDMT", "°")
    if v:
        a, _, t = v.partition("@")
        koy("mdmt", re.sub(r"\s*°\s*C", " °C", a.strip()), s)
        if t:
            koy("mdmt_basinc", bas(t), s)
    for r, sayfa, b in o.tablo("Pressure Summary", "Identifier"):
        if len(r) > 1 and re.match(r"[\d.]+$", r[1]):
            birim = re.search(r"\(([^)]+)\)", b[1] if len(b) > 1 else "")
            koy("tasarim_basinc", bas(f"{r[1]} {birim.group(1) if birim else ''}"), sayfa)
            break
    v, s = o.deger("LSR")
    m = re.search(r"\d+(?:\.\d+)?", v)
    if m and 0.3 < float(m.group(0)) < 3:
        koy("lsr", f"{float(m.group(0)):.3f}".rstrip("0").rstrip("."), s)
    v, s = o.deger("Design MDMT")
    if v and not p.get("mdmt"):
        koy("mdmt", re.sub(r"\s*°\s*C", " °C", v), s)

    # --- test
    v, s = o.deger("Shop test at user defined pressure")
    test_s = o.ozet.get("Hydrostatic Test", [-1])[0]
    if test_s >= 0:
        with pymupdf.open(yol) as d:
            t = d[test_s].get_text()
        m = re.search(r"(Horizontal|Vertical)\s+shop\s+(hydrostatic|pneumatic)\s+test", t, re.I)
        if m:
            koy("test_konumu", m.group(1).title(), test_s)
            koy("test_tipi", "Hydro" if m.group(2).lower().startswith("hyd") else "Pneumatic", test_s)
        m = re.search(r"Gauge pressure at\s*([-\d.]+)\s*°C\s*=\s*([\d.,]+)\s*(kgf?/cm2|MPa|bar|psi)", t, re.I)
        if m:
            koy("test_basinc", bas(f"{m.group(2)} {m.group(3)}"), test_s)
            p.bilgiler["test_sicaklik"] = f"{m.group(1)} °C"
    if v and not p.get("test_basinc"):
        koy("test_basinc", bas(v), s)

    # --- gövde ve kafalar (Thickness Summary)
    kurslar, kafa_satir = [], []
    for r, sayfa, b in o.tablo("Thickness Summary", "Component"):
        if len(r) < 7:
            continue
        ad = r[0]
        d = {"ad": ad, "malzeme": _malz(r[1]), "cap": r[2], "boy": _sayi(r[3]), "t": _sayi(r[4]),
             "t_yildiz": "*" in r[4], "ca": _sayi(r[6]), "e": _sayi(r[7]) if len(r) > 7 else "", "sayfa": sayfa}
        if re.match(r"Cylinder|Cone", ad):
            kurslar.append(d)
        elif re.match(r"(Ellipsoidal|Torispherical|Hemispherical|Flat|Conical|F&D)\b.*Head\b", ad) and r[1]:
            kafa_satir.append(d)
    if kurslar:
        s = kurslar[0]["sayfa"]
        cap = kurslar[0]["cap"]
        m = re.match(r"([\d,.]+)\s*(ID|OD)", cap)
        if m:
            koy("kabuk_cap", f"{m.group(1).replace(',', '')} mm {m.group(2)}", s)
        koy("kabuk_malzeme", kurslar[0]["malzeme"], s)
        tler = {k["t"] for k in kurslar}
        koy("kabuk_kalinlik", f"{kurslar[0]['t']} mm" if len(tler) == 1 else
            ", ".join(f"{k['t']} mm" for k in kurslar), s)
        koy("kabuk_ca", f"{kurslar[0]['ca']} mm", s)
        koy("kurs_sayisi", str(len(kurslar)), s)
        toplam = sum(float(k["boy"] or 0) for k in kurslar)
        if toplam:
            koy("kabuk_boy", f"{toplam:g} mm", s, uyar=False)
        p.bilgiler["kurslar"] = [{"no": str(i + 1), "cap": f"{_sayi(k['cap'])} mm {'OD' if 'OD' in k['cap'] else 'ID'}",
                                  "boy": f"{k['boy']} mm", "malzeme": k["malzeme"], "kalinlik": f"{k['t']} mm",
                                  "ca": f"{k['ca']} mm", "ad": k["ad"]} for i, k in enumerate(kurslar)]
    # radyografi: silindirlerin boyuna ve çevresel dikişleri
    boy, cevre = set(), set()
    for r, sayfa, b in o.tablo("Radiography Summary", "Component"):
        if len(r) >= 7 and re.match(r"Cylinder|Cone", r[0]):
            boy.add((r[2], sayfa))
            for x in (r[4], r[6]):
                if x and x != "N/A":
                    cevre.add((x, sayfa))
    for on, kume in (("boy", boy), ("cevre", cevre)):
        if len({x for x, _ in kume}) == 1:
            x, sayfa = next(iter(kume))
            rt, tip = _rt_tip(x)
            if rt:
                koy(f"{on}_rt", rt, sayfa)
            if tip:
                koy(f"{on}_dikis", tip, sayfa)
                e = asme.uw12_verim(tip, rt) if rt else None
                if e:
                    koy(f"{on}_e", f"{e * 100:g}", sayfa)
        elif len(kume) > 1:
            mesaj.append(f"Gövde {('boyuna' if on == 'boy' else 'çevresel')} dikişlerinde farklı radyografi: "
                         + "; ".join(sorted({x for x, _ in kume})))
    # kafalar
    yatay = "Horizontal"
    for i, ab in enumerate("ab"):
        if i >= len(kafa_satir):
            break
        k = kafa_satir[-1 - i] if len(kafa_satir) > 1 else kafa_satir[0]   # Head #1 önce
        s = k["sayfa"]
        koy(f"kafa_{ab}_malzeme", k["malzeme"], s)
        koy(f"kafa_{ab}_min", f"{k['t']} mm", s)
        koy(f"kafa_{ab}_ca", f"{k['ca']} mm", s)
        det = next((x for x in o.kafalar if x["ad"] == k["ad"]), {})
        ds = det.get("sayfa", s)
        if k["ad"].startswith("Ellipsoidal"):
            oran = _sayi(det.get("Head Ratio", "")) or "2"
            koy(f"kafa_{ab}_elips", f"{float(oran):g}:1", ds)
        elif k["ad"].startswith("Hemispherical"):
            koy(f"kafa_{ab}_yarikure", f"{float(_sayi(k['cap']) or 0) / 2:g} mm", ds)
        elif k["ad"].startswith("Torispherical"):
            for an, et in (("crown", "Crown Radius"), ("knuckle", "Knuckle Radius")):
                x = next((v for e, v in det.items() if isinstance(v, str) and e.startswith(et)), "")
                if x:
                    koy(f"kafa_{ab}_{an}", f"{_sayi(x)} mm", ds)
        kat = det.get("Category A joints", "")
        if kat:
            rt, tip = _rt_tip(kat)
            if rt:
                koy(f"kafa_{ab}_kat_rt", rt, ds)
            if tip:
                koy(f"kafa_{ab}_kat_tip", tip, ds)
                e = asme.uw12_verim(tip, rt) if rt else None
                if e:
                    koy(f"kafa_{ab}_kat_e", f"{e * 100:g}", ds)
        p.bilgiler.setdefault("kafa_adlari", {})[ab] = k["ad"]

    # --- destekler (Foundation Load Summary)
    v, s = o.deger("Support Type")
    n, _ = o.deger("Number of Saddles")
    if v.lower().startswith("saddle"):
        koy("diger_destek", f"Saddles ({_sayi(n) or '2'})", s)
        koy("destek_baglanti", "Welded to shell", s)
        koy("etek", "No", s)
        koy("kulak_sayisi", "-", s)
        koy("ayak_sayisi", "-", s)
        yatay = "Horizontal"
        koy("konum", yatay, s)
    elif v.lower().startswith("skirt"):
        koy("etek", "Yes", s)
        koy("konum", "Vertical", s)
        yatay = "Vertical"
    elif v.lower().startswith("leg"):
        n, _ = o.deger("Number of Legs")
        koy("ayak_sayisi", _sayi(n), s)
        koy("konum", "Vertical", s)
        yatay = "Vertical"
    elif v.lower().startswith("lug"):
        n, _ = o.deger("Number of Lugs")
        koy("kulak_sayisi", _sayi(n), s)
        koy("konum", "Vertical", s)
        yatay = "Vertical"
    if kafa_satir:
        yer = ("Left End", "Right End") if (p.get("konum") or yatay) == "Horizontal" else ("Top", "Bottom")
        for ab, y in zip("ab", yer):
            if p.get(f"kafa_{ab}_malzeme"):
                koy(f"kafa_{ab}_yer", y, kafa_satir[0]["sayfa"], uyar=False)

    # --- darbe testi, kapasite (Material / Weight Summary)
    v, s = o.deger("Components impact tested")
    t, _ = o.deger("Impact Test Temperature")
    hayir = [r[0] for r, _, b in o.tablo("Material Summary", "Identifier") if len(r) > 2 and r[2].lower() == "no"]
    if v and _sayi(v) not in ("", "0"):
        sic = re.sub(r"[()]", "", t).strip()
        if hayir:
            koy("darbe_testi", f"Yes - {_sayi(v)} components impact tested per UG-84 at {sic}; "
                f"not impact tested: {', '.join(hayir[:6])}", s)
        else:
            koy("darbe_testi", f"Yes - all pressure-retaining components impact tested per UG-84 at {sic}", s)
    elif v:
        koy("darbe_testi", "No - exempt per UCS-66", s)
    v, s = o.deger("Capacity", r"\d")
    if v:
        koy("kapasite", f"{v.split('|')[0].strip()} L", s)

    # --- nozullar
    nozullar = _nozullar(o)
    if nozullar:
        p.nozullar = nozullar
        p.kapaklar = [k for k in p.kapaklar if not k.startswith("Pressure-retaining cover")] + \
            [f"Pressure-retaining cover: {n.isaret} blind flange {b}" for n, b in
             ((n, n.__dict__.get("_kor", "")) for n in nozullar) if b]
        for n in nozullar:
            n.__dict__.pop("_kor", None)
        mesaj.append(f"COMPRESS nozul listesi: {len(nozullar)} nozul")
    p.bilgiler["compress_ozet"] = sorted(o.ozet)
    if o.ek_bolum:
        bas_s = min(s for _, s in o.ek_bolum)
        with pymupdf.open(yol) as d:
            ad = _hucre(d[bas_s - 1].get_text().split("\n")[0]) if bas_s > 0 else ""
        mesaj.append(f"Raporda s.{bas_s + 1}'den itibaren ikinci bir hesap bölümü var ({ad or 'ek hesap'}); "
                     "MDR için yalnız ilk (ana kap) bölümü kullanıldı. İç serpantin vb. ayrı bölme ise "
                     "formun iç bölme (14-18) satırlarını elle doldurun.")
    return mesaj


def _esdeger(a: str, b: str) -> bool:
    """Birim çevirerek karşılaştırır: '0.6276 MPa' == '6.4 kg/cm²'."""
    if ayni_deger(a, b):
        return True
    pa, pb = asme.basinc_mpa(a), asme.basinc_mpa(b)
    if pa is not None and pb is not None and max(abs(pa), abs(pb)) > 0:
        return abs(pa - pb) / max(abs(pa), abs(pb)) < 0.01
    ua, ub = asme.uzunluk_mm(a), asme.uzunluk_mm(b)
    if ua and ub and ("ID" in a.upper()) == ("ID" in b.upper()):
        return abs(ua - ub) < 0.5
    return False


def _rt_tip(x: str) -> tuple[str, str]:
    """'Full UW-11(a) / Type 1' -> ('Full', '1')"""
    rt = "Full" if re.match(r"Full", x, re.I) else "Spot" if re.match(r"Spot", x, re.I) else \
        "None" if re.match(r"None|No RT", x, re.I) else ""
    m = re.search(r"Type\s*(\d)", x)
    return rt, f"Type {m.group(1)}" if m else ""


def _nozullar(o: Okuyucu) -> list[Nozul]:
    nozullar: list[Nozul] = []
    son = None
    for r, sayfa, b in o.tablo("Nozzle Schedule", "Nozzle mark"):
        if len(r) < 9:
            continue
        isaret, ad, boyut, tur, malz = r[0], r[1], r[2], r[3], r[4]
        flans = r[8] if len(r) > 8 else ""
        kor = r[9] if len(r) > 9 else ""
        if isaret:
            nps = _nps(boyut) or _nps(flans)
            n = Nozul(isaret=isaret, amac=ad, adet="1", boyut=f"NPS {nps}" if nps else boyut,
                      nozul_malz=_malz(malz) if tur.lower().startswith("nozzle") else "",
                      kaynak=o.kaynak(sayfa))
            m = re.search(r"Class\s*(\d+)", flans)
            if m:
                n.sinif = m.group(1)
            m = re.search(r"\b(LWN|WN|SO|SW|LJ|THR\w*)\b", flans)
            if m:
                n.flans_tipi = m.group(1)
            m = re.search(r"\b(S?A-?\s?\d{2,3}(?:\s*Gr\.?\s*\w+)?)\s*$", flans)
            if m:
                n.flans_malz = _malz(m.group(1))
            if re.search(r"MANHOLE|HANDHOLE|INSPECTION|MUAYENE|ADAM\s*DELIGI", ad, re.I):
                n.muayene = True
                n.yer = "Shell"
            if kor and kor.lower() != "no":
                n.__dict__["_kor"] = f"{kor.replace('A105', 'SA-105')}"
            nozullar.append(n)
            son = n
        elif son and tur.lower().startswith("pad"):
            son.takviye = _malz(malz)
    ozet = {r[0]: r for r, _, _ in o.tablo("Nozzle Summary", "Nozzle mark") if r and r[0]}
    for n in nozullar:
        r = ozet.get(n.isaret)
        if not r or len(r) < 12:
            continue
        tn = _sayi(r[2])
        if tn:
            n.kalinlik = f"{tn} mm"
        ca = _sayi(r[11])
        if ca:
            n.ca = f"{ca} mm"
    return nozullar
