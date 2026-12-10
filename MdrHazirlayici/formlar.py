"""ASME BPVC VIII-1 Manufacturer's Data Report formlarını (U-1 ... U-5B) doldurur.

Şablonlar ASME'nin yayımladığı resmî doldurulabilir formlardır (sablonlar/resmi). U-1A için
alanlar elle eşlenmiştir; diğer formlarda form_esleme.py alanları yerleşimden tanıyarak eşler.

Metin alana sığmazsa (W-1(d)) alana "See U-4" yazılır ve bilgi U-4'e ilgili satır numarasıyla
taşınır. Varsayılan çıktı "düz" PDF'tir: yazılar gömülü yazı tipiyle sayfaya işlenir (Türkçe
harfler her görüntüleyicide doğru görünür). İstenirse form alanları düzenlenebilir bırakılır.
"""
from __future__ import annotations

import os
import sys

import pymupdf

import asme
import form_katalog
import kurallar
from model import Proje

MIN_PUNTO = 5.0
U4_SATIR = 24


def kaynak_yolu(*parca) -> str:
    taban = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(taban, *parca)


def yazi_tipi() -> str:
    # Arial ile aynı ölçülerdeki gömülü yazı tipi: her makinede aynı çıktı ve aranabilir metin
    for y in (kaynak_yolu("sablonlar", "LiberationSans-Regular.ttf"),
              "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
              "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"):
        if os.path.exists(y):
            return y
    return ""


class Olcer:
    def __init__(self):
        yol = yazi_tipi()
        self.font = pymupdf.Font(fontfile=yol) if yol else pymupdf.Font("helv")
        self.yol = yol

    def genislik(self, metin: str, punto: float) -> float:
        return self.font.text_length(metin, fontsize=punto)

    def punto(self, metin: str, rect: pymupdf.Rect, varsayilan: float) -> float | None:
        """Sığan en büyük punto; MIN_PUNTO'da da sığmazsa None."""
        p = min(varsayilan, max(MIN_PUNTO, rect.height * 0.9))
        while p >= MIN_PUNTO:
            if self.genislik(metin, p) <= rect.width - 2:
                return p
            p -= 0.25
        return None


def _satirla(olc: Olcer, metin: str, genislik: float, punto: float) -> list[str]:
    satirlar, simdi = [], ""
    for k in metin.split():
        aday = (simdi + " " + k).strip()
        if olc.genislik(aday, punto) <= genislik - 4:
            simdi = aday
        else:
            if simdi:
                satirlar.append(simdi)
            while olc.genislik(k, punto) > genislik - 4 and len(k) > 1:   # çok uzun kelimeyi böl
                kes = len(k)
                while kes > 1 and olc.genislik(k[:kes], punto) > genislik - 4:
                    kes -= 1
                satirlar.append(k[:kes])
                k = k[kes:]
            simdi = k
    if simdi:
        satirlar.append(simdi)
    return satirlar or [""]


class Doldurucu:
    """Bir proje için U-1A ve U-4 değerlerini hazırlar ve PDF'e yazar."""

    def __init__(self, p: Proje, ayirici: str = ".", form: str = "U-1A"):
        if form not in form_katalog.FORMLAR:
            raise ValueError(f"Bilinmeyen form: {form}")
        self.p = p
        self.ayirici = ayirici
        self.form = form
        self.olc = Olcer()
        self.u4: list[list[str]] = []           # [madde, metin]
        self.u1a: dict[str, str] = {}           # alan adı -> metin (seçilen formun alanları)
        self._remarks_alanlari: list[str] = []
        self._rect: dict[str, tuple[pymupdf.Rect, float]] = {}
        with pymupdf.open(form_katalog.form_yolu(form)) as d:
            for sayfa in d:
                for w in sayfa.widgets():
                    self._rect[w.field_name] = (pymupdf.Rect(w.rect), w.text_fontsize or 8)

    @property
    def degerler(self) -> dict[str, str]:
        return self.u1a

    # ------------------------------------------------------------ yardımcılar
    def _v(self, an: str, bos: str = "-") -> str:
        v = self.p.get(an)
        return asme.ondalik(v, self.ayirici) if v else bos

    def sigar(self, alan: str, metin: str) -> bool:
        r, fs = self._rect[alan]
        return self.olc.punto(metin, r, fs) is not None

    def koy(self, alan: str, metin: str, madde: str = "", etiket: str = "", tasma: str = "See U-4"):
        """Sığarsa alana yaz; sığmazsa alana 'See U-4', metni U-4'e."""
        metin = (metin or "").strip() or "-"
        if self.sigar(alan, metin):
            self.u1a[alan] = metin
        else:
            self.u1a[alan] = tasma
            self.u4.append([madde, f"{etiket}: {metin}" if etiket else metin])

    # ------------------------------------------------------------ form seçimi
    def hazirla(self):
        self.u4 = []
        self.u1a = {}
        self._remarks_alanlari = []
        if self.form == "U-1A":
            self._hazirla_u1a()
        elif self.form == "U-4":
            notlar = kurallar.otomatik_notlar(self.p) + [list(x) for x in self.p.notlar if any(x)]
            for m, t in notlar:
                if [m, t] not in self.u4:
                    self.u4.append([m, asme.ondalik(t, self.ayirici) if m != "Line 4" else t])
        else:
            import form_esleme
            form_esleme.Esleyici(self, self.form).doldur()
            if self._remarks_alanlari:
                self.u1a[self._remarks_alanlari[0]] = "See attached Form U-4" if self.u4 else "None"
        for alan, metin in self.elle().items():
            if alan in self._rect:
                self.u1a[alan] = metin
        return self

    def elle(self, form: str | None = None) -> dict[str, str]:
        """Programdaki 'Form alanları' sekmesinde elle yazılan değerler (alan adı -> metin)."""
        return dict(self.p.bilgiler.get("elle_alanlar", {}).get(form or self.form, {}))

    # ------------------------------------------------------------ U-1A değerleri
    def _hazirla_u1a(self):
        p, v, koy = self.p, self._v, self.koy
        # Satır 1-3
        ad, adres = p.get("imalatci"), p.get("imalatci_adres")
        if self.sigar("Name and address of Manufacturer", f"{ad}, {adres}"):
            self.u1a["Name and address of Manufacturer"] = f"{ad}, {adres}"
        else:
            self.u1a["Name and address of Manufacturer"] = f"{ad} (see U-4 for address)" \
                if self.sigar("Name and address of Manufacturer", f"{ad} (see U-4 for address)") else "See U-4"
            self.u4.append(["Line 1", f"{ad}, {adres}" if not self.sigar("Name and address of Manufacturer",
                                                                         f"{ad} (see U-4 for address)") else adres])
        koy("Name and address of Purchaser", v("musteri"), "Line 2")
        koy("Name and address", v("kurulum_yeri"), "Line 3")
        # Satır 4
        koy("Horizontal or vertical tank", f"{p.get('konum')} {p.get('tanim')}".strip() or "-", "Line 4", "Type")
        koy("Manufacturers serial number", v("seri_no"), "Line 4", "Serial No.")
        koy("CRN", v("crn"), "Line 4", "CRN")
        koy("Drawing number", v("cizim_no"), "Line 4", "Drawing No.")
        koy("National Board number", v("nb_no"), "Line 4", "National Board No.")
        koy("Year built", v("yil"), "Line 4")
        # Satır 5
        baski = p.get("kod_baski")
        koy("Edition and Addenda if applicable date", f"{baski} Edition" if baski.isdigit() else v("kod_baski"), "Line 5")
        koy("Code Case numbers", v("code_case"), "Line 5", "Code Cases")
        koy("Special service per UG120d", v("ozel_servis"), "Line 5", "Special service")
        # Satır 6
        koy("Material spec number grade", v("kabuk_malzeme"), "Line 6", "Shell material")
        koy("Nominal thickness", v("kabuk_kalinlik"), "Line 6")
        koy("Corr allow", v("kabuk_ca"), "Line 6")
        koy("Inner diameter", v("kabuk_cap"), "Line 6", "Shell diameter")
        koy("Length overall", v("kabuk_boy"), "Line 6", "Shell length")
        self._flanslar(p.govde_flanslari, [
            ("NoRow{}", "TypeRow{}", "IDRow{}", "ODRow{}", "Flange ThkRow{}", "Min Hub ThkRow{}", "MaterialRow{}",
             "How AttachedRow{}", "LocationRow{}", "Num  SizeRow{}", "Bolting MaterialRow{}", "Washer OD ID ThkRow{}",
             "Washer MaterialRow{}")], 4, "Line 6", "Body flange on shell", ilk_sutun_yer=False)
        # Satır 7
        koy("Long welded dbl sngl lap butt", v("boy_dikis"), "Line 7", "Long. joint")
        koy("RT spot or full", v("boy_rt"), "Line 7")
        koy("Eff", v("boy_e"), "Line 7")
        koy("HT temp", v("isil_islem_sicaklik"), "Line 7", "PWHT temperature")
        koy("Time hr", v("isil_islem_sure"), "Line 7", "PWHT time")
        koy("Girth welded dbl sngl lap butt", v("cevre_dikis"), "Line 7", "Girth joint")
        koy("RT spot", v("cevre_rt"), "Line 7")
        koy("Eff_2", v("cevre_e"), "Line 7")
        koy("No of courses", v("kurs_sayisi"), "Line 7")
        # Satır 8
        for ab, alan in (("a", "Material spec number grade or type HT  time and temp"),
                         ("b", "Material spec number grade or type HT  time and temp_2")):
            ht = p.get(f"kafa_{ab}_isil")
            metin = v(f"kafa_{ab}_malzeme") + (f" / {ht}" if ht and ht not in ("-", "N/A") else "")
            koy(alan, metin, "Line 8", f"Head ({ab}) material / H.T.")
        for ab in ("a", "b"):
            for alan, an in (("Location Top Bottom Ends", "yer"), ("Min", "min"), ("Corr", "ca"), ("Crown", "crown"),
                             ("Knuckle", "knuckle"), ("Elliptical Ratio", "elips"), ("Conical Apex Angle", "koni"),
                             ("Hemispherical Radius", "yarikure"), ("Flat Diameter", "duz"), ("Convex", "konveks"),
                             ("Concave", "konkav"), ("Type", "kat_tip"), ("Full Spot None", "kat_rt"), ("Eff", "kat_e")):
                koy(alan + ab, v(f"kafa_{ab}_{an}"), "Line 8", f"Head ({ab}) {alan}")
        self._flanslar(p.kafa_flanslari, [
            ("Locationa", "Typea_2", "IDa", "ODa", "Flange Thka", "Min Hub Thka", "Materiala", "How Attacheda",
             None, "Num  Sizea", "Bolting Materiala", "Washer OD ID Thka", "Text3"),
            ("LocationRow2_2", "TypeRow2_2", "IDRow2_2", "ODRow2_2", "Flange ThkRow2_2", "Min Hub ThkRow2_2",
             "MaterialRow2_2", "How AttachedRow2_2", None, "Num  SizeRow2_2", "Bolting MaterialRow2_2",
             "Washer OD ID ThkRow2_2", "Text4")], 2, "Line 8", "Body flange on head", ilk_sutun_yer=True)
        # Satır 9
        koy("Internal", v("mawp_ic"), "Line 9", "MAWP internal")
        koy("External", v("mawp_dis"), "Line 9", "MAWP external")
        koy("Internal_2", v("sicaklik_ic"), "Line 9", "Max. temp. internal")
        koy("External_2", v("sicaklik_dis"), "Line 9", "Max. temp. external")
        koy("at", v("mdmt"), "Line 9", "MDMT")
        koy("Hydro pneu or comb test pressure", v("mdmt_basinc"), "Line 9", "MDMT at")
        tip = p.get("test_tipi") or "Hydro"
        koy("undefined_2", f"{v('test_basinc')} ({tip})", "Line 9", "Test pressure")
        koy("undefined_3", v("proof_test"), "Line 9", "Proof test")
        # Satır 10
        self._nozullar()
        # Satır 11
        koy("Yes or no", v("etek"), "Line 11", "Skirt")
        koy("Number", v("kulak_sayisi"), "Line 11", "Lugs")
        koy("Number_2", v("ayak_sayisi"), "Line 11", "Legs")
        koy("Describe", v("diger_destek"), "Line 11", "Other supports")
        koy("Where and how", v("destek_baglanti"), "Line 11", "Attached")
        # Satır 12
        koy("Name of part item number Manufacturers name and identifying stamp", v("kismi_rapor"), "Line 12",
            "Partial Data Reports")
        notlar = kurallar.otomatik_notlar(p) + [list(x) for x in p.notlar if any(x)]
        gorulen = set()
        for m, t in notlar:
            if (m, t) not in gorulen:
                gorulen.add((m, t))
                self.u4.append([m, asme.ondalik(t, self.ayirici) if m != "Line 4" else t])
        self.u1a["items of the report"] = "See attached Form U-4" if self.u4 else "None"
        # sayfa numaraları ve 2. sayfa
        self.u1a.update({"of": "1", "undefined": "2", "Page": "2", "of_2": "2"})
        koy("Manufactured by", v("imalatci"), "Line 1")
        self.u1a["Manufacturers Serial No 1"] = self.u1a.get("Manufacturers serial number", v("seri_no"))
        self.u1a["CRN_2"] = self.u1a.get("CRN", "-")
        self.u1a["National Board No"] = self.u1a.get("National Board number", "-")
        koy("conform to the ASME BOILER AND PRESSURE VESSEL CODE Section VIII Division 1 U Certificate of Authorization number",
            v("yetki_no"), "Certificate")
        koy("expires", v("yetki_bitis"), "Certificate")
        koy("Co name", v("firma_kisa"), "Certificate")
        koy("Vessel constructed by", v("firma_kisa"), "Certificate")
        koy("at_2", v("imal_yeri"), "Certificate", "Vessel constructed at")
        koy("I the undersigned holding a valid commission issued by the National Board of Boiler and Pressure Vessel Inspectors and employed by",
            v("ai_firma"), "Certificate")
        koy("of_3", v("ai_firma_yer"), "Certificate")
        if p.get("ai_komisyon"):
            koy("Commissions", p.get("ai_komisyon"), "Certificate")

    def _flanslar(self, satirlar, alan_sablonlari, adet, madde, etiket, ilk_sutun_yer):
        from model import FLANS_SUTUNLARI
        anahtarlar = [k for k, _ in FLANS_SUTUNLARI]
        sigmayan = []
        for i in range(adet):
            sablon = alan_sablonlari[0] if len(alan_sablonlari) == 1 else alan_sablonlari[i]
            veri = satirlar[i] if i < len(satirlar) else {}
            if i == adet - 1 and len(satirlar) > adet:
                sigmayan = satirlar[i:]
                veri = {}
            for j, alan in enumerate(sablon):
                if alan is None:
                    continue
                alan = alan.format(i + 1) if "{}" in alan else alan
                an = anahtarlar[j]
                if ilk_sutun_yer and j == 0:
                    an = "yer"
                metin = str(veri.get(an, "") or "-")
                if sigmayan and j == 0:
                    metin = "See U-4"
                self.koy(alan, metin, madde, f"{etiket} {i + 1} {an}")
        for r in sigmayan:
            self.u4.append([madde, f"{etiket}: " + ", ".join(f"{a}: {r.get(a)}" for a in anahtarlar if r.get(a))])

    NOZUL_ALANLARI = [
        ("Purpose Inlet Outlet Drain etcRow{}", "amac"), (None, "adet"), ("Diameter or SizeRow{}", "boyut"),
        (None, "tip"), ("NozzleRow{}", "nozul_malz"), ("FlangeRow{}", "flans_malz"), ("NomRow{}", "kalinlik"),
        ("CorrRow{}", "ca"), ("Reinforcement MaterialRow{}", "takviye"), ("NozzleRow{}_2", "baglanti_nozul"),
        ("FlangeRow{}_2", "baglanti_flans"), ("Location Insp OpenRow{}", "yer")]
    NO_ALANI = {1: "NoRow1_2", 2: "NoRow2_2", 3: "NoRow3_2", 4: "NoRow4_2", 5: "NoRow5", 6: "NoRow6"}
    TIP_ALANI = {1: "TypeRow1_2", 2: "TypeRow2_3", 3: "TypeRow3_2", 4: "TypeRow4_2", 5: "TypeRow5", 6: "TypeRow6"}

    def _nozullar(self):
        gruplar = kurallar.nozul_gruplari(self.p)
        satir = 6
        tasan = gruplar[satir - 1:] if len(gruplar) > satir else []
        gosterilen = gruplar[:satir - 1] if tasan else gruplar
        for i in range(1, satir + 1):
            g = gosterilen[i - 1] if i <= len(gosterilen) else None
            for sablon, an in self.NOZUL_ALANLARI:
                alan = (self.NO_ALANI[i] if an == "adet" else self.TIP_ALANI[i] if an == "tip" else sablon.format(i))
                if g is None:
                    metin = "-"
                    if tasan and i == satir and an == "amac":
                        metin = ", ".join(x for t in tasan for x in t["isaretler"]) + " - See U-4"
                        if not self.sigar(alan, metin):
                            metin = "See U-4"
                    self.u1a[alan] = metin
                    continue
                metin = str(g.get(an) or "-")
                if an in ("kalinlik", "ca"):
                    metin = asme.ondalik(metin, self.ayirici)
                if self.sigar(alan, metin):
                    self.u1a[alan] = metin
                else:
                    self.u1a[alan] = "See U-4"
                    # flanş sınıfı/tipi U-4'te toplu olarak zaten yazılıyor (kurallar.otomatik_notlar)
                    if not (an == "tip" and not g.get("ozel_tip")):
                        self.u4.append(["Line 10", f"{', '.join(g['isaretler'])} - {self._nozul_baslik(an)}: {metin}"])
        for g in tasan:
            self.u4.append(["Line 10", f"{', '.join(g['isaretler'])}: qty {g['adet']}, {g['boyut']}, {g['tip']}, "
                            f"nozzle {g['nozul_malz'] or '-'}, flange {g['flans_malz'] or '-'}, nom. thk. "
                            f"{asme.ondalik(g['kalinlik'] or '-', self.ayirici)}, corr. {asme.ondalik(g['ca'] or '-', self.ayirici)}, "
                            f"reinf. {g['takviye'] or '-'}, attachment {g['baglanti_nozul'] or '-'} / {g['baglanti_flans'] or '-'}"
                            + (f", location {g['yer']}" if g['yer'] else "")])

    @staticmethod
    def _nozul_baslik(an):
        return {"amac": "Purpose", "boyut": "Size", "tip": "Type", "nozul_malz": "Nozzle material",
                "flans_malz": "Flange material", "kalinlik": "Nom. thickness", "ca": "Corr.",
                "takviye": "Reinforcement material", "baglanti_nozul": "Attachment (nozzle)",
                "baglanti_flans": "Attachment (flange)", "yer": "Location"}.get(an, an)

    # ------------------------------------------------------------ U-4 satırları
    def u4_satirlari(self) -> list[tuple[str, str]]:
        """[madde, metin] listesini 459 pt genişlikteki U-4 satırlarına böler; madde no yalnız ilk satırda."""
        sonuc = []
        genislik = 590 - 131
        onceki = None
        for madde, metin in sorted(self.u4, key=lambda x: _madde_sira(x[0])):
            parcalar = _satirla(self.olc, metin, genislik, 7)
            for j, s in enumerate(parcalar):
                sonuc.append((madde if (j == 0 and madde != onceki) else "", s))
            onceki = madde
        return sonuc

    # ------------------------------------------------------------ PDF yazma
    def yaz(self, klasor: str, duzenlenebilir: bool = False, birlestir: bool = False) -> list[str]:
        self.hazirla()
        seri = (self.p.get("seri_no") or "MDR").replace("/", "-").replace("\\", "-")
        ana = None
        if self.form != "U-4":
            ana = pymupdf.open(form_katalog.form_yolu(self.form))
            self._sayfalara_yaz(ana, self.u1a, duzenlenebilir)
            for sayfa in ana:
                self._test_tipini_isaretle(sayfa)
        u4ler = []
        satirlar = self.u4_satirlari()
        sayfa_sayisi = max(1, -(-len(satirlar) // U4_SATIR)) if (satirlar or self.form == "U-4") else 0
        elle_u4 = self.elle("U-4")
        for k in range(sayfa_sayisi):
            d = pymupdf.open(form_katalog.form_yolu("U-4"))
            deg = self._u4_ust()
            deg.update(elle_u4)
            for i, (m, t) in enumerate(satirlar[k * U4_SATIR:(k + 1) * U4_SATIR], start=1):
                deg[f"Item Number {i}"] = m
                deg[f"Remarks {i}"] = t
            if sayfa_sayisi > 1:   # birden çok U-4: devam sayfası olduğunu belirt
                deg.setdefault(f"Remarks {U4_SATIR}", "")
            self._sayfalara_yaz(d, deg, duzenlenebilir, u4=True)
            if sayfa_sayisi > 1:
                d[0].insert_text((450, 770), f"Sheet {k + 1} of {sayfa_sayisi}", fontsize=7, fontname="helv")
            u4ler.append(d)
        os.makedirs(klasor, exist_ok=True)
        cikti = []
        if ana is None:          # yalnız U-4
            ana = u4ler.pop(0)
        if birlestir and u4ler:
            for d in u4ler:
                ana.insert_pdf(d)
            yol = os.path.join(klasor, f"MDR_{seri}_{self.form}_U-4.pdf")
            ana.save(yol, garbage=3, deflate=True)
            cikti.append(yol)
            u4ler = []
        else:
            ek = "_1" if self.form == "U-4" and u4ler else ""
            yol = os.path.join(klasor, f"MDR_{seri}_{self.form}{ek}.pdf")
            ana.save(yol, garbage=3, deflate=True)
            cikti.append(yol)
            bas = 2 if self.form == "U-4" else 1
            for k, d in enumerate(u4ler, start=bas):
                ek = f"_{k}" if len(u4ler) > 1 or self.form == "U-4" else ""
                yol = os.path.join(klasor, f"MDR_{seri}_U-4{ek}.pdf")
                d.save(yol, garbage=3, deflate=True)
                cikti.append(yol)
        return cikti

    def _test_tipini_isaretle(self, sayfa):
        """Test basıncı satırı: uygulanmayan test tiplerinin (Hydro./pneu./comb.) üstünü çizer."""
        tip = (self.p.get("test_tipi") or "Hydro").lower()
        secili = "comb" if tip.startswith("comb") else "pneu" if tip.startswith("pneu") else "hydro"
        for h in sayfa.search_for("Hydro., pneu., or comb."):
            for kelime, ad in (("Hydro.", "hydro"), ("pneu.", "pneu"), ("comb.", "comb")):
                if ad == secili:
                    continue
                for r in sayfa.search_for(kelime, clip=h + (-1, -1, 1, 1)):
                    y = (r.y0 + r.y1) / 2 + 0.5
                    sayfa.draw_line((r.x0, y), (r.x1 - 1.5, y), color=(0, 0, 0), width=0.7)

    def _u4_ust(self) -> dict[str, str]:
        p, v = self.p, self._v
        return {
            "1 Manufactured and certified by": v("imalatci"),
            "Name and address of Manufacturer": v("imalatci_adres"),
            "Name and address of Purchaser": v("musteri"),
            "Name and address": v("kurulum_yeri"),
            "Horizontal vertical or sphere": v("konum"),
            "Tank separator heat exch etc": v("tanim"),
            "Manufacturers serial number": v("seri_no"),
            "CRN": v("crn"),
            "Drawing number": "See Line 4" if any(m == "Line 4" for m, _ in self.u4) else v("cizim_no"),
            "National Board number": v("nb_no"),
            "Year built": v("yil"),
            "Certificate of Authorization  Type": v("yetki_tipi"),
            "No": v("yetki_no"),
            "Expires": v("yetki_bitis"),
            "Manufacturer": v("firma_kisa"),
            "National Board incl endorsements": p.get("ai_komisyon"),
        }

    def _sayfalara_yaz(self, doc, degerler: dict[str, str], duzenlenebilir: bool, u4: bool = False):
        for sayfa in doc:
            if not duzenlenebilir and self.olc.yol:
                sayfa.insert_font(fontname="mdr", fontfile=self.olc.yol)
            for w in list(sayfa.widgets()):
                metin = degerler.get(w.field_name, "")
                if duzenlenebilir:
                    if metin:
                        w.field_value = _winansi(metin)
                        w.text_fontsize = self.olc.punto(metin, pymupdf.Rect(w.rect), w.text_fontsize or 8) or MIN_PUNTO
                        w.update()
                    continue
                if metin:
                    r = pymupdf.Rect(w.rect)
                    fs = self.olc.punto(metin, r, w.text_fontsize or 8) or MIN_PUNTO
                    while fs > 3 and self.olc.genislik(metin, fs) > r.width - 2:
                        fs -= 0.25
                    y = r.y0 + (r.height + fs * 0.72) / 2
                    sayfa.insert_text((r.x0 + 1.5, y), metin, fontsize=fs,
                                      fontname="mdr" if self.olc.yol else "helv", color=(0, 0, 0))
            if not duzenlenebilir:
                for w in list(sayfa.widgets()):
                    sayfa.delete_widget(w)


def _madde_sira(m: str) -> tuple:
    import re
    x = re.search(r"\d+", m or "")
    return (0 if x else 1, int(x.group(0)) if x else 0)


_TR_ASCII = str.maketrans({"ş": "s", "Ş": "S", "ğ": "g", "Ğ": "G", "ı": "i", "İ": "I"})


def _winansi(metin: str) -> str:
    """Form alanlarının Helvetica yazı tipinde bulunmayan Türkçe harfleri sadeleştirir."""
    return metin.translate(_TR_ASCII)
