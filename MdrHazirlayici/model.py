"""MDR veri modeli: Form U-1A / U-4 satırlarının karşılığı olan alanlar.

Her alan bir değer ve bir kaynak taşır (çizim / hesap / ayar / kural / elle), böylece ekranda
hangi bilginin nereden geldiği görünür. Alan tanımlarındaki 'w3' sütunu ASME BPVC VIII-1
Nonmandatory Appendix W, Table W-3'teki talimat numarasıdır.
"""
from __future__ import annotations

import copy
import json
from dataclasses import asdict, dataclass, field

# (anahtar, ekrandaki ad, sekme, Table W-3 no, açıklama)
ALANLAR: list[tuple[str, str, str, str, str]] = [
    # --- Genel (Satır 1-5)
    ("imalatci", "1. İmalatçı adı", "Genel", "(1)", "ASME Yetki Belgesindeki ad"),
    ("imalatci_adres", "1. İmalatçı adresi", "Genel", "(1)", "Sokak, şehir, ülke"),
    ("musteri", "2. Alıcı (ad ve adres)", "Genel", "(2)", ""),
    ("kurulum_yeri", "3. Kurulum yeri (kullanıcı, adres)", "Genel", "(3)", "Bilinmiyorsa 'Not known'"),
    ("konum", "4. Tip: Horizontal / Vertical", "Genel", "(4)", ""),
    ("tanim", "4. Tanım: Tank, separator...", "Genel", "(5)", ""),
    ("seri_no", "4. İmalatçı seri no", "Genel", "(8)", "UG-116(a)(5)"),
    ("crn", "4. CRN", "Genel", "(9)", "Kanada kaydı yoksa N/A"),
    ("cizim_no", "4. Çizim no (revizyonlu)", "Genel", "(10)", "Genel montaj + malzeme listesi"),
    ("nb_no", "4. National Board no", "Genel", "(12)", ""),
    ("yil", "4. İmal yılı", "Genel", "", ""),
    ("kapasite", "4. Kapasite (U-3, U-3A, U-3P)", "Genel", "(6)", "ör. 3.8 m³ - hesap raporundaki hacim"),
    ("cizim_hazirlayan", "4. Çizimi hazırlayan (U-2, U-2A)", "Genel", "(11)", "Boşsa imalatçı adı yazılır"),
    ("kod_baski", "5. Kod baskısı", "Genel", "(13)", "ör. 2025"),
    ("code_case", "5. Code Case no", "Genel", "(14)", ""),
    ("ozel_servis", "5. Özel servis UG-120(d)", "Genel", "(15)", "lethal, low temperature, unfired steam boiler, direct fired"),
    # --- Gövde (Satır 6)
    ("kabuk_malzeme", "6. Gövde malzemesi", "Gövde ve dikiş", "(20)", "ör. SA-516 Gr. 70"),
    ("kabuk_kalinlik", "6. Gövde nominal kalınlık", "Gövde ve dikiş", "(21)", "Korozyon payı dahil"),
    ("kabuk_ca", "6. Korozyon payı", "Gövde ve dikiş", "(22)", "UG-25"),
    ("kabuk_cap", "6. Çap (iç/dış)", "Gövde ve dikiş", "(18)", ""),
    ("kabuk_boy", "6. Gövde boyu (kafalar hariç)", "Gövde ve dikiş", "(17)", ""),
    # --- Dikişler (Satır 7)
    ("boy_dikis", "7. Boyuna dikiş tipi (Table UW-12)", "Gövde ve dikiş", "(23)", "Type 1..6 / S / E / W"),
    ("boy_rt", "7. Boyuna dikiş RT (Full/Spot/None)", "Gövde ve dikiş", "(24)", "UW-11"),
    ("boy_e", "7. Boyuna dikiş verimi E (%)", "Gövde ve dikiş", "(24)", "Table UW-12"),
    ("isil_islem_sicaklik", "7. Isıl işlem sıcaklığı", "Gövde ve dikiş", "(27)", "PWHT yoksa N/A"),
    ("isil_islem_sure", "7. Isıl işlem süresi (saat)", "Gövde ve dikiş", "(27)", ""),
    ("cevre_dikis", "7. Çevresel dikiş tipi (Table UW-12)", "Gövde ve dikiş", "(25)", ""),
    ("cevre_rt", "7. Çevresel dikiş RT", "Gövde ve dikiş", "(26)", ""),
    ("cevre_e", "7. Çevresel dikiş verimi E (%)", "Gövde ve dikiş", "(26)", ""),
    ("kurs_sayisi", "7. Kurs (course) sayısı", "Gövde ve dikiş", "(16)", "Kafalar arası gövde parçası sayısı"),
    # --- Kafalar (Satır 8)
    ("kafa_a_malzeme", "8(a) Kafa malzemesi", "Kafalar", "(20)", ""),
    ("kafa_a_isil", "8(a) Isıl işlem (sıcaklık, süre)", "Kafalar", "(27)", ""),
    ("kafa_a_yer", "8(a) Yeri (Top/Bottom/Ends)", "Kafalar", "", ""),
    ("kafa_a_min", "8(a) Şekillendirme sonrası min. kalınlık", "Kafalar", "(28)", "Korozyon payı dahil"),
    ("kafa_a_ca", "8(a) Korozyon payı", "Kafalar", "(22)", ""),
    ("kafa_a_crown", "8(a) Crown radius", "Kafalar", "(29)", "Torisferik için"),
    ("kafa_a_knuckle", "8(a) Knuckle radius", "Kafalar", "(30)", ""),
    ("kafa_a_elips", "8(a) Elips oranı", "Kafalar", "", "ör. 2:1"),
    ("kafa_a_koni", "8(a) Koni tepe açısı", "Kafalar", "", ""),
    ("kafa_a_yarikure", "8(a) Yarıküre yarıçapı", "Kafalar", "", ""),
    ("kafa_a_duz", "8(a) Düz kafa çapı", "Kafalar", "", ""),
    ("kafa_a_konveks", "8(a) Basınç tarafı: Convex", "Kafalar", "", "Yes / -"),
    ("kafa_a_konkav", "8(a) Basınç tarafı: Concave", "Kafalar", "", "Yes / -"),
    ("kafa_a_kat_tip", "8(a) Kategori A dikiş tipi", "Kafalar", "(31)", "Dikişsiz ise -"),
    ("kafa_a_kat_rt", "8(a) Kategori A RT", "Kafalar", "(31)", ""),
    ("kafa_a_kat_e", "8(a) Kategori A verim", "Kafalar", "(31)", ""),
    ("kafa_b_malzeme", "8(b) Kafa malzemesi", "Kafalar", "(20)", ""),
    ("kafa_b_isil", "8(b) Isıl işlem (sıcaklık, süre)", "Kafalar", "(27)", ""),
    ("kafa_b_yer", "8(b) Yeri (Top/Bottom/Ends)", "Kafalar", "", ""),
    ("kafa_b_min", "8(b) Şekillendirme sonrası min. kalınlık", "Kafalar", "(28)", ""),
    ("kafa_b_ca", "8(b) Korozyon payı", "Kafalar", "(22)", ""),
    ("kafa_b_crown", "8(b) Crown radius", "Kafalar", "(29)", ""),
    ("kafa_b_knuckle", "8(b) Knuckle radius", "Kafalar", "(30)", ""),
    ("kafa_b_elips", "8(b) Elips oranı", "Kafalar", "", ""),
    ("kafa_b_koni", "8(b) Koni tepe açısı", "Kafalar", "", ""),
    ("kafa_b_yarikure", "8(b) Yarıküre yarıçapı", "Kafalar", "", ""),
    ("kafa_b_duz", "8(b) Düz kafa çapı", "Kafalar", "", ""),
    ("kafa_b_konveks", "8(b) Basınç tarafı: Convex", "Kafalar", "", ""),
    ("kafa_b_konkav", "8(b) Basınç tarafı: Concave", "Kafalar", "", ""),
    ("kafa_b_kat_tip", "8(b) Kategori A dikiş tipi", "Kafalar", "(31)", ""),
    ("kafa_b_kat_rt", "8(b) Kategori A RT", "Kafalar", "(31)", ""),
    ("kafa_b_kat_e", "8(b) Kategori A verim", "Kafalar", "(31)", ""),
    # --- Basınç (Satır 9)
    ("mawp_ic", "9. MAWP iç", "Basınç ve test", "(35)", "UG-118"),
    ("mawp_dis", "9. MAWP dış", "Basınç ve test", "(35)", "Tam vakum ise FV"),
    ("sicaklik_ic", "9. MAWP'deki maks. sıcaklık (iç)", "Basınç ve test", "(36)", ""),
    ("sicaklik_dis", "9. MAWP'deki maks. sıcaklık (dış)", "Basınç ve test", "(36)", ""),
    ("mdmt", "9. MDMT", "Basınç ve test", "(37)", ""),
    ("mdmt_basinc", "9. MDMT'deki basınç (at)", "Basınç ve test", "(37)", ""),
    ("test_tipi", "9. Test tipi (Hydro/Pneu/Comb)", "Basınç ve test", "(39)", ""),
    ("test_basinc", "9. Test basıncı (test konumunda tepede)", "Basınç ve test", "(39)", "UG-99(b) / UG-100"),
    ("test_konumu", "Test konumu (Vertical/Horizontal)", "Basınç ve test", "(39)", "Dikey test ise Remarks'a yazılır"),
    ("lsr", "En düşük gerilme oranı LSR", "Basınç ve test", "", "UG-99(b) kontrolü için"),
    ("tasarim_basinc", "Tasarım basıncı (iç)", "Basınç ve test", "", "Kontrol için"),
    ("proof_test", "9. Proof test", "Basınç ve test", "(40)", "Yoksa -"),
    ("darbe_testi", "Darbe testi (impact) durumu", "Basınç ve test", "(38)", "Remarks'a yazılır"),
    # --- Destek (Satır 11)
    ("etek", "11. Etek (skirt) var mı (Yes/No)", "Destek ve notlar", "(51)", ""),
    ("kulak_sayisi", "11. Kulak (lug) sayısı", "Destek ve notlar", "(51)", ""),
    ("ayak_sayisi", "11. Ayak (leg) sayısı", "Destek ve notlar", "(51)", ""),
    ("diger_destek", "11. Diğer destek (tanım)", "Destek ve notlar", "(51)", "ör. Saddles 2"),
    ("destek_baglanti", "11. Bağlantı (nereye, nasıl)", "Destek ve notlar", "(51)", "ör. Welded to shell"),
    ("kismi_rapor", "12. Kısmi data raporları (U-2/U-2A)", "Destek ve notlar", "(52)", "Yoksa -"),
    # --- Sertifika (2. sayfa)
    ("yetki_no", "'U' yetki belgesi no", "Firma", "(58)", ""),
    ("yetki_bitis", "Yetki belgesi bitiş tarihi", "Firma", "(58)", ""),
    ("yetki_tipi", "Yetki belgesi tipi (U-4 için)", "Firma", "(54)", "ör. U"),
    ("firma_kisa", "Firma kısa adı (Co. name)", "Firma", "(58)", ""),
    ("imal_yeri", "İmalat yeri adresi (Vessel constructed at)", "Firma", "(60)", ""),
    ("ai_firma", "Müfettiş firması (employed by)", "Firma", "(60)", ""),
    ("ai_firma_yer", "Müfettiş firması yeri (of)", "Firma", "(60)", ""),
    ("ai_komisyon", "Müfettiş NB komisyon no", "Firma", "(61)", "İmza sırasında da yazılabilir"),
    ("um_yetki_no", "'UM' yetki belgesi no (U-3, U-3A, U-3P)", "Firma", "(58)", "UM damgalı kaplar için"),
    ("um_yetki_bitis", "'UM' yetki belgesi bitiş tarihi", "Firma", "(58)", ""),
    ("ci_no", "Certified Individual NB CI no (U-3 formları)", "Firma", "(59)", ""),
]

ALAN_ADI = {a[0]: a[1] for a in ALANLAR}
W3 = {a[0]: a[3] for a in ALANLAR}

# Firma ayarlarından gelen ve her projede aynı kalan alanlar
FIRMA_ALANLARI = ["imalatci", "imalatci_adres", "yetki_no", "yetki_bitis", "yetki_tipi", "firma_kisa",
                  "imal_yeri", "ai_firma", "ai_firma_yer", "ai_komisyon", "kod_baski", "um_yetki_no",
                  "um_yetki_bitis", "ci_no"]

NOZUL_SUTUNLARI = [
    ("isaret", "İşaret(ler)"), ("amac", "Amaç"), ("adet", "Adet"), ("boyut", "Çap/Boyut"),
    ("tip", "Tip (Cl./yüzey)"), ("nozul_malz", "Nozul malz."), ("flans_malz", "Flanş malz."),
    ("kalinlik", "Nom. kalınlık"), ("ca", "Kor. payı"), ("takviye", "Takviye malz."),
    ("baglanti_nozul", "Bağlantı nozul"), ("baglanti_flans", "Bağlantı flanş"), ("yer", "Yer (muayene)"),
]

FLANS_SUTUNLARI = [
    ("no", "No/Yer"), ("tip", "Tip"), ("id", "ID"), ("od", "OD"), ("kalinlik", "Flanş kal."),
    ("hub", "Min hub kal."), ("malzeme", "Malzeme"), ("baglanti", "Bağlantı"), ("yer", "Konum"),
    ("civata", "Adet & ölçü"), ("civata_malz", "Cıvata malz."), ("pul", "Pul (OD,ID,kal)"),
    ("pul_malz", "Pul malz."),
]


@dataclass
class Deger:
    deger: str = ""
    kaynak: str = ""      # "çizim: X.pdf s.1", "hesap: Y.pdf s.12", "ayar", "kural", "elle"
    uyari: str = ""       # çelişki vb.


@dataclass
class Nozul:
    isaret: str = ""
    amac: str = ""
    adet: str = "1"
    boyut: str = ""
    tip: str = ""
    nozul_malz: str = ""
    flans_malz: str = ""
    kalinlik: str = ""
    ca: str = ""
    takviye: str = ""
    baglanti_nozul: str = ""
    baglanti_flans: str = ""
    yer: str = ""
    # Formda görünmeyen ama kurallarda kullanılan bilgiler
    sinif: str = ""        # flanş sınıfı (150, 300...)
    yuzey: str = ""        # RF, FF, RTJ
    flans_tipi: str = ""   # WN, LWN, SO, SW, blind...
    muayene: bool = False  # muayene açıklığı (manhole/handhole)
    kaynak: str = ""


@dataclass
class Proje:
    alanlar: dict[str, Deger] = field(default_factory=dict)
    nozullar: list[Nozul] = field(default_factory=list)
    govde_flanslari: list[dict] = field(default_factory=list)
    kafa_flanslari: list[dict] = field(default_factory=list)
    notlar: list[list[str]] = field(default_factory=list)   # [madde no, açıklama] -> U-4
    kapaklar: list[str] = field(default_factory=list)       # basınç tutan kapak + cıvata bilgisi (W-3 (53))
    dosyalar: list[dict] = field(default_factory=list)       # {"yol":..., "tur": "cizim"/"hesap"}
    bilgiler: dict = field(default_factory=dict)             # çıkarımda bulunan ek bilgiler (rüzgar, deprem...)

    def __post_init__(self):
        for a in ALANLAR:
            self.alanlar.setdefault(a[0], Deger())

    # kısa erişim
    def get(self, anahtar: str) -> str:
        return self.alanlar[anahtar].deger.strip() if anahtar in self.alanlar else ""

    def set(self, anahtar: str, deger, kaynak: str = "", ezme: bool = True, uyari: str = ""):
        deger = "" if deger is None else str(deger).strip()
        mevcut = self.alanlar.setdefault(anahtar, Deger())
        if not deger:
            return
        if mevcut.deger and not ezme:
            if not ayni_deger(mevcut.deger, deger) and not mevcut.uyari:
                mevcut.uyari = f"Diğer kaynakta farklı: '{deger}' ({kaynak})"
            return
        mevcut.deger, mevcut.kaynak = deger, kaynak
        if uyari:
            mevcut.uyari = uyari

    def kopya(self) -> "Proje":
        return copy.deepcopy(self)

    def json(self) -> str:
        return json.dumps(asdict(self), ensure_ascii=False, indent=1)

    @staticmethod
    def jsondan(metin: str) -> "Proje":
        v = json.loads(metin)
        p = Proje()
        for k, d in v.get("alanlar", {}).items():
            p.alanlar[k] = Deger(**d)
        p.nozullar = [Nozul(**{k: x for k, x in n.items() if k in Nozul.__dataclass_fields__})
                      for n in v.get("nozullar", [])]
        for k in ("govde_flanslari", "kafa_flanslari", "notlar", "kapaklar", "dosyalar", "bilgiler"):
            setattr(p, k, v.get(k, getattr(p, k)))
        return p


def ayni_deger(a: str, b: str) -> bool:
    """'1260 mm' == '1260.000 mm', '0,60 MPa' == '0.600 MPa', '-18 °C' == '-18.0 °C'."""
    import re
    if _normal(a) == _normal(b):
        return True
    sa = re.findall(r"-?\d+(?:[.,]\d+)?", a)
    sb = re.findall(r"-?\d+(?:[.,]\d+)?", b)
    harf = lambda s: re.sub(r"[^a-z]", "", s.lower().replace("id", "").replace("od", ""))
    if sa and len(sa) == len(sb) and harf(a) == harf(b):
        return all(abs(float(x.replace(",", ".")) - float(y.replace(",", "."))) < 1e-6 for x, y in zip(sa, sb))
    return False


def _normal(s: str) -> str:
    return "".join(ch for ch in s.lower().replace(",", ".") if ch.isalnum() or ch == ".")
