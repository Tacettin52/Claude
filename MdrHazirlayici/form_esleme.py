"""Seçilen ASME formunun alanlarını proje verisiyle eşleştirir (U-1A dışındaki formlar).

form_katalog her alanın madde numarasını, etiketini, alt açıklamasını ve tablo sütununu çıkarır;
burada bu bilgiler Table W-3 talimatlarına göre proje alanlarına bağlanır. Eşleşmeyen alanlar boş
kalır ve programdaki "Form alanları" sekmesinden elle doldurulabilir.
"""
from __future__ import annotations

import re

import asme
import form_katalog
import kurallar
from form_katalog import Alan

# İç hazne / ısı değiştirici maddeleri: tek cidarlı kapta "N/A"
_HX_MADDE = ("tubesheet", "tubes")
_CEKET = ("type of jacket",)


def _n(s: str) -> str:
    s = (s or "").lower().replace("’", "'").replace("—", "-")
    return re.sub(r"\s+", " ", s).strip()


def _yazilacak_satir_no(a: Alan) -> int:
    if a.satir_etiketi in ("(a)", "(b)", "(c)"):
        return "abc".index(a.satir_etiketi[1]) + 1
    return a.satir


class Esleyici:
    """d: formlar.Doldurucu (koy/sigar/u1a/u4 yardımcıları için)."""

    def __init__(self, d, form: str):
        self.d = d
        self.p = d.p
        self.form = form
        self.kat = form_katalog.katalog(form)
        self.hx = "heat exch" in _n(self.p.get("tanim")) or "exchanger" in _n(self.p.get("tanim"))
        self.ceketli = "jacket" in _n(self.p.get("tanim")) or "jkt" in _n(self.p.get("tanim"))

    # ------------------------------------------------------------------ yardımcılar
    def v(self, an, bos="-"):
        return self.d._v(an, bos)

    def koy(self, a: Alan, metin: str, madde: str = "", etiket: str = ""):
        self.d.koy(a.ad, metin, madde or self._madde(a), etiket or a.aciklama.split(" / ")[-1])

    def _madde(self, a: Alan) -> str:
        return f"Line {a.bolum}" if a.bolum else "Certificate"

    # ------------------------------------------------------------------ ana
    def doldur(self):
        p = self.p
        alanlar = sorted(self.kat.alanlar, key=lambda a: (a.sayfa, round(a.rect[1]), a.rect[0]))
        self._sayfa_numaralari(alanlar)
        tablolar: dict[tuple, list[Alan]] = {}
        tekler: list[Alan] = []
        for a in alanlar:
            if a.ad in self.d.u1a:
                continue
            if a.sutun:
                tablolar.setdefault(self._tablo_turu(a), []).append(a)
            else:
                tekler.append(a)
        # numaralı maddelerin tek alanları (aynı maddede soldan sağa, yukarıdan aşağıya)
        gruplar: dict[tuple, list[Alan]] = {}
        for a in tekler:
            gruplar.setdefault((a.sayfa, a.bolum, a.blok), []).append(a)
        for (sayfa, bolum, blok), liste in gruplar.items():
            if blok:
                self._sertifika(blok, liste)
            else:
                self._madde_alanlari(bolum, liste)
        for (tur, sayfa, bolum), liste in tablolar.items():
            self._tablo(tur, sayfa, bolum, liste)
        # U-4'e taşan ve otomatik notlar
        notlar = kurallar.otomatik_notlar(p) + [list(x) for x in p.notlar if any(x)]
        gorulen = {tuple(x) for x in self.d.u4}
        for m, t in notlar:
            m = self._madde_cevir(m)
            if (m, t) not in gorulen:
                gorulen.add((m, t))
                self.d.u4.append([m, asme.ondalik(t, self.d.ayirici) if m != "Line 4" else t])

    # U-1A satır numaraları -> seçilen formdaki madde numaraları
    _U1A_KARSILIK = {
        "U-1": {"Line 6": "Line 6", "Line 7": "Line 6", "Line 8": "Line 7", "Line 9": "Line 9", "Line 10": "Line 19",
                "Line 11": "Line 20", "Line 12": "Line 22"},
        "U-2": {"Line 6": "Line 6", "Line 7": "Line 6", "Line 8": "Line 7", "Line 9": "Line 9", "Line 10": "Line 19",
                "Line 11": "Line 21", "Line 12": "Line 22"},
        "U-3": {"Line 6": "Line 6", "Line 7": "Line 6", "Line 8": "Line 7", "Line 9": "Line 9", "Line 10": "Line 19",
                "Line 11": "Line 20", "Line 12": "Line 22"},
        "U-2A": {"Line 6": "Line 6", "Line 7": "Line 6", "Line 8": "Line 7", "Line 9": "Line 8", "Line 10": "Line 11",
                 "Line 11": "Line 13", "Line 12": "Line 14"},
        "U-3A": {"Line 9": "Line 9", "Line 10": "Line 10", "Line 11": "Line 11", "Line 12": "Line 12"},
        "U-1P": {"Line 9": "Line 10", "Line 10": "Line 12", "Line 11": "Line 13", "Line 12": "Line 15"},
        "U-3P": {"Line 9": "Line 10", "Line 10": "Line 12", "Line 11": "Line 13", "Line 12": "Line 15"},
    }

    def _madde_cevir(self, m: str) -> str:
        tablo = self._U1A_KARSILIK.get(self.form)
        if not tablo or m not in tablo:
            return m
        return tablo[m]

    # ------------------------------------------------------------------ sayfa başlığı
    def _sayfa_numaralari(self, alanlar):
        n = self.kat.sayfa_sayisi
        for s in range(n):
            ust = sorted([a for a in alanlar if a.sayfa == s and a.rect[1] < 85 and a.rect[0] > 440
                          and a.rect[2] - a.rect[0] < 60], key=lambda a: a.rect[0])
            if len(ust) >= 2:
                self.d.u1a[ust[0].ad] = str(s + 1)
                self.d.u1a[ust[1].ad] = str(n)

    # ------------------------------------------------------------------ sertifikalar
    def _sertifika(self, blok: str, liste: list[Alan]):
        b = _n(blok)
        saha = "field assembly" in b
        for a in liste:
            e, alt = _n(a.etiket), _n(a.alt)
            if saha:          # sahada montaj yoksa boş kalır (elle doldurulabilir)
                continue
            if "compliance" in b:
                um = self.form.startswith("U-3")
                if "certificate of authorization" in e:
                    self.koy(a, self.v("um_yetki_no" if um else "yetki_no"), "Certificate")
                elif e.startswith("expires"):
                    self.koy(a, self.v("um_yetki_bitis" if um else "yetki_bitis"), "Certificate")
                elif e.startswith("name") or "(manufacturer)" in alt:
                    self.koy(a, self.v("firma_kisa"), "Certificate")
                elif "ci number" in alt or "certificate number" in e:
                    if self.p.get("ci_no"):
                        self.koy(a, self.p.get("ci_no"), "Certificate")
            elif "inspection" in b:
                if "employed by" in e or e.startswith("i the undersigned") or (not e and a.rect[0] < 100):
                    self.koy(a, self.v("ai_firma"), "Certificate", "Inspector's employer")
                elif e == "of":
                    self.koy(a, self.v("ai_firma_yer"), "Certificate", "Inspector's employer location")
                elif "commission" in e or "commission" in alt:
                    if self.p.get("ai_komisyon"):
                        self.koy(a, self.p.get("ai_komisyon"), "Certificate")

    # ------------------------------------------------------------------ tek alanlı maddeler
    def _madde_alanlari(self, bolum: int, liste: list[Alan]):
        p, v = self.p, self.v
        for i, a in enumerate(liste):
            e, alt, bm = _n(a.etiket), _n(a.alt), _n(a.bolum_metni)
            ad = _n(a.ad)
            # sayfa başı tekrarları (2. ve 3. sayfa)
            if e == "manufactured by":
                self.koy(a, v("imalatci"), "Line 1")
            elif e.startswith("manufacturer's serial no") or "serial number" in alt or "serial no" in alt:
                self.koy(a, v("seri_no"), "Line 4", "Serial No.")
            elif e == "crn" or alt == "(crn)" or ad in ("crn", "crn_2", "crn_3", "crn no"):
                self.koy(a, v("crn"), "Line 4", "CRN")
            elif e.startswith("national board no") or "national board number" in alt or "national board no" in alt:
                self.koy(a, v("nb_no"), "Line 4", "National Board No.")
            elif "year built" in alt or e == "year built" or ad == "year built":
                self.koy(a, v("yil"), "Line 4", "Year built")
            elif "drawing prepared by" in alt:
                self.koy(a, p.get("cizim_hazirlayan") or v("imalatci"), "Line 4", "Drawing prepared by")
            elif "drawing number" in alt or "drawing no" in alt or ad == "dwg no":
                self.koy(a, v("cizim_no"), "Line 4", "Drawing No.")
            elif "capacity" in alt:
                self.koy(a, v("kapasite"), "Line 4", "Capacity")
            # 1-3
            elif bm.startswith("manufactured and certified by") or "name and address of manufacturer" in alt:
                ikinci = len(liste) > 1 and i > 0
                if len(liste) == 1:
                    self.koy(a, f"{p.get('imalatci')}, {p.get('imalatci_adres')}".strip(", ") or "-", "Line 1")
                elif ikinci:
                    self.koy(a, v("imalatci_adres"), "Line 1", "Manufacturer address")
                else:
                    self.koy(a, v("imalatci"), "Line 1")
            elif bm.startswith("manufactured for") or "name and address of purchaser" in alt:
                self.koy(a, v("musteri"), "Line 2")
            elif bm.startswith("location of installation"):
                self.koy(a, v("kurulum_yeri"), "Line 3")
            # 4
            elif alt.startswith("(horizontal"):
                self.koy(a, v("konum"), "Line 4", "Type")
            elif alt.startswith("(tank") or "description of vessel part" in alt or alt.startswith("(gasketed"):
                self.koy(a, v("tanim"), "Line 4", "Type")
            # 5
            elif "edition" in alt:
                baski = p.get("kod_baski")
                self.koy(a, f"{baski} Edition" if baski.isdigit() else v("kod_baski"), "Line 5", "Code edition")
            elif "code case" in alt or e == "code case":
                self.koy(a, v("code_case"), "Line 5", "Code Cases")
            elif "special service" in alt:
                self.koy(a, v("ozel_servis"), "Line 5", "Special service")
            # gövde
            elif "number of courses" in e or "no. of courses" in e:
                self.koy(a, self._na_ic(a) or v("kurs_sayisi"), self._madde(a))
            elif "overall length" in e:
                self.koy(a, self._na_ic(a) or v("kabuk_boy"), self._madde(a), "Shell overall length")
            # kafalar
            elif bm.startswith("heads") and "material spec" in alt:
                ab = "a" if e.startswith("heads") or i == 0 else "b"
                if self._ic_hazne(a):
                    self.koy(a, "N/A", self._madde(a))
                    continue
                ht = p.get(f"kafa_{ab}_isil")
                metin = v(f"kafa_{ab}_malzeme") + (f" / {ht}" if ht and ht not in ("-", "N/A") else "")
                self.koy(a, metin, self._madde(a), f"Head ({ab}) material / H.T.")
            # ceket
            elif bm.startswith(_CEKET):
                if not self.ceketli:
                    self.koy(a, "N/A", self._madde(a))
            # basınç
            elif "mawp" in bm or bm.startswith("chamber"):
                self._mawp(a, liste, i)
            elif bm.startswith("impact test"):
                if self._ic_hazne(a):
                    self.koy(a, "N/A", self._madde(a))
                elif "test temperature" in e:
                    dt = p.get("darbe_testi")
                    m = re.search(r"\bat\s*(-?\d+(?:[.,]\d+)?\s*°\s*[CF])", dt)
                    self.koy(a, "N/A" if dt.lower().startswith("no") or not dt else
                             asme.ondalik(m.group(1), self.d.ayirici) if m else "See Remarks", self._madde(a))
                else:
                    dt = p.get("darbe_testi") or "-"
                    # sıcaklık ayrı alana yazılır: "... at -18 °C" kısmını at
                    dt = re.sub(r"\s*\bat\s*-?\d+(?:[.,]\d+)?\s*°\s*[CF]\b", "", dt)
                    if not self.d.sigar(a.ad, dt):
                        dt = "No (see Remarks)" if dt.lower().startswith("no") else "Yes (see Remarks)"
                    self.koy(a, dt, self._madde(a), "Impact test")
            elif bm.startswith("hydro") or "test pressure" in e or "test press" in e:
                if self._ic_hazne(a):
                    self.koy(a, "N/A", self._madde(a))
                elif "proof" in e:
                    self.koy(a, v("proof_test"), self._madde(a), "Proof test")
                else:
                    tip = p.get("test_tipi") or "Hydro"
                    self.koy(a, f"{v('test_basinc')} ({tip})", self._madde(a), "Test pressure")
            elif bm.startswith(_HX_MADDE):
                if not self.hx:
                    self.koy(a, "N/A", self._madde(a))
            elif bm.startswith("supports"):
                self._destek(a)
            elif "partial data reports" in bm or bm.startswith("manufacturer's partial"):
                self.koy(a, v("kismi_rapor") if i == 0 else "", self._madde(a), "Partial Data Reports")
            elif bm.startswith("remarks"):
                pass        # notlar yazılırken doldurulur (_aciklamalar)
            elif bm.startswith("frame compression"):
                pass
        if liste and _n(liste[0].bolum_metni).startswith("remarks"):
            self._aciklamalar(liste)

    def _ic_hazne(self, a: Alan) -> bool:
        """U-1/U-2/U-3 2. sayfa 14-18. maddeler: ceketli kabın iç haznesi / eşanjör kanalı."""
        return self.form in ("U-1", "U-2", "U-3") and a.sayfa == 1 and 14 <= a.bolum <= 18 \
            and not (self.hx or self.ceketli)

    def _na_ic(self, a: Alan) -> str:
        return "N/A" if self._ic_hazne(a) else ""

    def _mawp(self, a: Alan, liste: list[Alan], i: int):
        p, v = self.p, self.v
        if self._ic_hazne(a):
            self.koy(a, "N/A", self._madde(a))
            return
        e, bm = _n(a.etiket), _n(a.bolum_metni)
        if bm.startswith("chamber 2"):
            return      # plakalı eşanjörün 2. haznesi: elle
        if bm.startswith("chamber"):
            sira = [x for x in liste]
            k = sira.index(a)
            ad = ["mawp_ic", "sicaklik_ic", "mdmt", "mdmt_basinc", "test_basinc"]
            if k < len(ad):
                metin = v(ad[k])
                if ad[k] == "test_basinc":
                    metin = f"{metin} ({p.get('test_tipi') or 'Hydro'})"
                self.koy(a, metin, self._madde(a))
            return
        ic_dis = [x for x in liste if _n(x.alt) in ("(internal)", "(external)")]
        if a in ic_dis:
            k = sorted(ic_dis, key=lambda x: x.rect[0]).index(a)
            an = ["mawp_ic", "mawp_dis", "sicaklik_ic", "sicaklik_dis"][k] if k < 4 else ""
            if an:
                self.koy(a, v(an), self._madde(a), {"mawp_ic": "MAWP internal", "mawp_dis": "MAWP external",
                                                    "sicaklik_ic": "Max. temp. internal",
                                                    "sicaklik_dis": "Max. temp. external"}[an])
        elif "min. design metal temp" in e or e.startswith("min design"):
            self.koy(a, v("mdmt"), self._madde(a), "MDMT")
        elif e == "at":
            self.koy(a, v("mdmt_basinc"), self._madde(a), "MDMT at")

    def _destek(self, a: Alan):
        v = self.v
        e = _n(a.etiket)
        if "skirt" in e:
            self.koy(a, v("etek"), self._madde(a), "Skirt")
        elif e.startswith("lugs") or e.endswith("lugs"):
            self.koy(a, v("kulak_sayisi"), self._madde(a), "Lugs")
        elif e.startswith("legs") or e.endswith("legs"):
            self.koy(a, v("ayak_sayisi"), self._madde(a), "Legs")
        elif e.startswith("other"):
            self.koy(a, v("diger_destek"), self._madde(a), "Other supports")
        elif e.startswith("attached"):
            self.koy(a, v("destek_baglanti"), self._madde(a), "Supports attached")

    def _aciklamalar(self, liste: list[Alan]):
        """Remarks satırları: U-4'e gidecek bilgi varsa ilk satıra atıf, yoksa 'None'."""
        satirlar = sorted(liste, key=lambda a: (a.rect[1], a.rect[0]))
        self.d._remarks_alanlari = [a.ad for a in satirlar]

    # ------------------------------------------------------------------ tablolar
    def _tablo_turu(self, a: Alan) -> tuple:
        t, bm = _n(a.tablo), _n(a.bolum_metni)
        if "flanges on shells" in t:
            tur = "govde_flans"
        elif "flanges on heads" in t:
            tur = "kafa_flans"
        elif bm.startswith("shell"):
            tur = "kabuk"
        elif bm.startswith("heads"):
            tur = "kafa"
        elif bm.startswith("nozzles"):
            tur = "nozul"
        elif bm.startswith("identification of part"):
            tur = "parca"
        else:
            tur = "diger:" + bm
        return (tur, a.sayfa, a.bolum)

    def _tablo(self, tur, sayfa, bolum, liste: list[Alan]):
        satirlar: dict[int, list[Alan]] = {}
        for a in liste:
            satirlar.setdefault(_yazilacak_satir_no(a), []).append(a)
        for s in satirlar.values():
            s.sort(key=lambda a: a.rect[0])
        ic = self._ic_hazne(liste[0])
        if ic:
            ilk = satirlar.get(1, [])
            if ilk:
                self.d.u1a[ilk[0].ad] = "N/A"
            return
        if tur == "kabuk":
            self._kabuk(satirlar)
        elif tur == "kafa":
            self._kafa(satirlar)
        elif tur in ("govde_flans", "kafa_flans"):
            self._flans(tur, satirlar)
        elif tur == "nozul":
            self._nozul(satirlar)
        elif tur == "parca":
            self._parca(satirlar)

    @staticmethod
    def _sutun(a: Alan) -> str:
        s = _n(a.sutun)
        if s in ("?", ""):
            s = _n(re.sub(r"(Row\d+(_\d+)?|[ab])$", "", a.ad))
        return f"{_n(a.ust_sutun)} | {s}"

    @staticmethod
    def _sira_ekle(liste: list[Alan]) -> list[tuple[Alan, str, int]]:
        """(alan, sütun adı, aynı adlı sütunlar arasındaki sırası) - soldan sağa."""
        sayac: dict[str, int] = {}
        sonuc = []
        for a in sorted(liste, key=lambda a: a.rect[0]):
            s = Esleyici._sutun(a).split("|")[-1].strip()
            anahtar = "full" if s.startswith("full") else s.rstrip(".")
            k = sayac.get(anahtar, 0)
            sayac[anahtar] = k + 1
            sonuc.append((a, anahtar, k))
        return sonuc

    def _kabuk(self, satirlar):
        kurslar = self.p.bilgiler.get("kurslar") or []
        if len(kurslar) > 1 and len(satirlar) > 1:
            return self._kabuk_kurslar(satirlar, kurslar)
        v = self.v
        n = self.p.get("kurs_sayisi")
        tek = {"no": lambda: f"1-{n}" if n.isdigit() and int(n) > 1 else "1",
               "diameter": lambda: v("kabuk_cap"), "length": lambda: v("kabuk_boy"),
               "nom": lambda: v("kabuk_kalinlik"), "corr": lambda: v("kabuk_ca"),
               "temp": lambda: v("isil_islem_sicaklik"), "time": lambda: v("isil_islem_sure")}
        dikis = {"type": "dikis", "full": "rt", "eff": "e"}
        for a, s, k in self._sira_ekle(satirlar.get(1, [])):
            if s.startswith("spec") or s == "material":
                metin = v("kabuk_malzeme")
            elif s in dikis:        # 1. Type/RT/Eff boyuna (Cat. A), 2. çevresel dikiş
                metin = v(f"{'boy' if k == 0 else 'cevre'}_{dikis[s]}")
            elif s in tek:
                metin = tek[s]()
            else:
                continue
            self.koy(a, metin, self._madde(a), f"Shell {_n(a.ust_sutun)} {_n(a.sutun)}".replace("  ", " "))

    def _kabuk_kurslar(self, satirlar, kurslar):
        """Her gövde kursu (course) ayrı satıra; satır yetmezse son satır 'See U-4', kalanlar U-4'e."""
        v, f = self.v, (lambda x: asme.ondalik(x, self.d.ayirici) if x else "-")
        satir_nolari = sorted(satirlar)
        tasma = len(kurslar) > len(satir_nolari)
        dikis = {"type": "dikis", "full": "rt", "eff": "e"}
        alan = {"no": "no", "diameter": "cap", "length": "boy", "nom": "kalinlik", "corr": "ca"}
        for i, no in enumerate(satir_nolari):
            k = kurslar[i] if i < len(kurslar) else None
            son_tasma = tasma and i == len(satir_nolari) - 1
            for a, s, j in self._sira_ekle(satirlar[no]):
                if son_tasma:
                    self.d.u1a[a.ad] = "See U-4" if s == "no" else ""
                    continue
                if k is None:
                    if i == len(kurslar):        # ilk boş satır
                        self.d.u1a[a.ad] = "-"
                    continue
                if s.startswith("spec") or s == "material":
                    metin = k.get("malzeme") or v("kabuk_malzeme")
                elif s in dikis:
                    metin = v(f"{'boy' if j == 0 else 'cevre'}_{dikis[s]}")
                elif s in alan:
                    metin = f(k.get(alan[s], ""))
                elif s == "temp":
                    metin = v("isil_islem_sicaklik")
                elif s == "time":
                    metin = v("isil_islem_sure")
                else:
                    continue
                self.koy(a, metin, self._madde(a), f"Shell course {k.get('no')} {_n(a.sutun)}")
        if tasma:
            bolum = satirlar[satir_nolari[0]][0].bolum
            for k in kurslar[len(satir_nolari) - 1:]:
                self.d.u4.append([f"Line {bolum}", f"Shell course {k['no']}: diameter {f(k['cap'])}, length {f(k['boy'])}, "
                                  f"{k['malzeme']}, nom. thk. {f(k['kalinlik'])}, corr. {f(k['ca'])}"])

    _KAFA = [("location", "yer"), ("min", "min"), ("corr", "ca"), ("crown", "crown"), ("knuckle", "knuckle"),
             ("elliptical", "elips"), ("ratio", "elips"), ("conical", "koni"), ("apex", "koni"), ("hemis", "yarikure"),
             ("flat", "duz"), ("convex", "konveks"), ("concave", "konkav"), ("full", "kat_rt"), ("eff", "kat_e"),
             ("type", "kat_tip")]

    def _kafa(self, satirlar):
        for no, liste in satirlar.items():
            if no not in (1, 2):
                continue
            ab = "ab"[no - 1]
            for a in liste:
                s = self._sutun(a).split("|")[-1].strip()
                for k, an in self._KAFA:
                    if s.startswith(k) or k in s.split():
                        self.koy(a, self.v(f"kafa_{ab}_{an}"), self._madde(a), f"Head ({ab}) {a.sutun}")
                        break

    _FLANS = [("no", "no"), ("location", "yer"), ("type", "tip"), ("id", "id"), ("od", "od"),
              ("flange thk", "kalinlik"), ("min hub", "hub"), ("how attached", "baglanti"), ("num", "civata"),
              ("bolting material", "civata_malz"), ("washer material", "pul_malz"), ("washer", "pul"),
              ("material", "malzeme")]

    def _flans(self, tur, satirlar):
        veri = self.p.govde_flanslari if tur == "govde_flans" else self.p.kafa_flanslari
        adet = max(satirlar) if satirlar else 0
        tasan = veri[adet - 1:] if len(veri) > adet else []
        etiket = "Body flange on shell" if tur == "govde_flans" else "Body flange on head"
        for no in sorted(satirlar):
            r = veri[no - 1] if no <= len(veri) else None
            if tasan and no == adet:
                r = None
            if r is None and not (tasan and no == adet) and (no > 1 or veri):
                continue
            for j, a in enumerate(satirlar[no]):
                s = self._sutun(a).split("|")[-1].strip()
                an = next((x for k, x in self._FLANS if s.startswith(k)), None)
                if an is None:
                    continue
                if tasan and no == adet:
                    self.d.u1a[a.ad] = "See U-4" if j == 0 else ""
                    continue
                if r is None:      # hiç flanş yok: ilk satıra "-"
                    self.d.u1a[a.ad] = "-"
                    continue
                if tur == "kafa_flans" and an == "no":
                    an = "yer"
                self.koy(a, str(r.get(an, "") or "-"), self._madde(a), f"{etiket} {no} {an}")
        from model import FLANS_SUTUNLARI
        for r in tasan:
            self.d.u4.append([f"Line {satirlar[adet][0].bolum}" if satirlar.get(adet) else "Line 6",
                              f"{etiket}: " + ", ".join(f"{a}: {r.get(a)}" for a, _ in FLANS_SUTUNLARI if r.get(a))])

    @staticmethod
    def _nozul_an(s: str, k: int) -> str | None:
        if s.startswith("purpose") or "drain" in s or "inlet" in s:
            return "amac"
        if s in ("no", "qty"):
            return "adet"
        if s.startswith("diameter") or s.startswith("dia") or s.endswith("size"):
            return "boyut"
        if s == "type":
            return "tip"
        if s == "nozzle":        # 1. malzeme, 2. bağlantı detayı
            return "nozul_malz" if k == 0 else "baglanti_nozul"
        if s == "flange":
            return "flans_malz" if k == 0 else "baglanti_flans"
        if s.startswith("nom"):
            return "kalinlik"
        if s.startswith("corr") or s.startswith("c.a"):
            return "ca"
        if "reinforcement" in s:
            return "takviye"
        if "rating" in s:
            return "sinif"
        if s.startswith("location"):
            return "yer"
        return None

    def _nozul(self, satirlar):
        gruplar = kurallar.nozul_gruplari(self.p)
        n = max(satirlar) if satirlar else 0
        tasan = gruplar[n - 1:] if len(gruplar) > n else []
        gosterilen = gruplar[:n - 1] if tasan else gruplar
        madde = f"Line {next(iter(satirlar.values()))[0].bolum}" if satirlar else "Line 19"
        for no in sorted(satirlar):
            g = gosterilen[no - 1] if no <= len(gosterilen) else None
            for a, s, k in self._sira_ekle(satirlar[no]):
                an = self._nozul_an(s, k)
                if an is None:
                    continue
                if g is None:
                    if tasan and no == n and an == "amac":
                        metin = ", ".join(x for t in tasan for x in t["isaretler"]) + " - See U-4"
                        self.d.u1a[a.ad] = metin if self.d.sigar(a.ad, metin) else "See U-4"
                    elif no == 1:
                        self.d.u1a[a.ad] = "-"
                    continue
                metin = str(g.get(an) or "-")
                if an == "sinif":
                    metin = f"Cl. {metin}" if metin not in ("-", "") and metin.isdigit() else metin
                if an in ("kalinlik", "ca"):
                    metin = asme.ondalik(metin, self.d.ayirici)
                if self.d.sigar(a.ad, metin):
                    self.d.u1a[a.ad] = metin
                elif an == "amac" and self.d.sigar(a.ad, ", ".join(g["isaretler"])):
                    # amaç sığmıyorsa yalnız işaretler; amaç U-4'e
                    self.d.u1a[a.ad] = ", ".join(g["isaretler"])
                    self.d.u4.append([madde, f"{metin}"])
                else:
                    self.d.u1a[a.ad] = "See U-4"
                    if not (an == "tip" and not g.get("ozel_tip")):
                        self.d.u4.append([madde, f"{', '.join(g['isaretler'])} - {self.d._nozul_baslik(an)}: {metin}"])
        for g in tasan:
            self.d.u4.append([madde, f"{', '.join(g['isaretler'])}: qty {g['adet']}, {g['boyut']}, {g['tip']}, "
                              f"nozzle {g['nozul_malz'] or '-'}, flange {g['flans_malz'] or '-'}, nom. thk. "
                              f"{asme.ondalik(g['kalinlik'] or '-', self.d.ayirici)}, corr. "
                              f"{asme.ondalik(g['ca'] or '-', self.d.ayirici)}, reinf. {g['takviye'] or '-'}, "
                              f"attachment {g['baglanti_nozul'] or '-'} / {g['baglanti_flans'] or '-'}"
                              + (f", location {g['yer']}" if g['yer'] else "")])

    _PARCA = [("name of part", "tanim"), ("quantity", "_bir"), ("line no", "_bos"), ("identification", "seri_no"),
              ("drawing", "cizim_no"), ("crn", "crn"), ("national board", "nb_no"), ("year", "yil")]

    def _parca(self, satirlar):
        for a in satirlar.get(1, []):
            s = self._sutun(a)
            for k, an in self._PARCA:
                if k in s:
                    metin = "1" if an == "_bir" else "" if an == "_bos" else self.v(an)
                    if metin:
                        self.koy(a, metin, self._madde(a), f"Part {a.sutun}")
                    break


def alan_listesi(form: str) -> list[Alan]:
    return sorted(form_katalog.katalog(form).alanlar, key=lambda a: (a.sayfa, round(a.rect[1]), a.rect[0]))
