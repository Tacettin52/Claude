"""MDR Hazırlayıcı testleri:  python test_mdr.py  (pytest gerekmez)"""
import os
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import asme  # noqa: E402
import cikar  # noqa: E402
import formlar  # noqa: E402
import kurallar  # noqa: E402
import pdfmetin  # noqa: E402
from model import Nozul, Proje, ayni_deger  # noqa: E402

KLASOR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "ornekler")
hata = 0


def esit(ad, bulunan, beklenen):
    global hata
    ok = bulunan == beklenen
    hata += not ok
    print(f"{'TAMAM' if ok else 'HATA '} {ad}: {bulunan!r}" + ("" if ok else f" (beklenen {beklenen!r})"))


# --- yardımcılar
esit("malzeme 1", asme.malzeme_bul("SA 516 Gr.70"), ["SA-516 Gr. 70"])
esit("malzeme 2", asme.malzeme_bul("SA105N"), ["SA-105N"])
esit("malzeme 3", asme.malzeme_bul("SA-240 TP304L"), ["SA-240 TP304L"])
esit("malzeme 4", asme.malzeme_bul("SA-350 LF2 CL.1"), ["SA-350 LF2 Cl. 1"])
esit("boyut DN", asme.boyut_yaz("DN80"), "NPS 3 (DN 80)")
esit("boyut inç", asme.boyut_yaz('1 1/2"'), "NPS 1-1/2 (DN 40)")
esit("schedule", asme.schedule_kalinlik("4", "80"), 8.56)
esit("UW-12 tip", asme.uw12_tip_bul(0.85, "Spot"), "Type 1")
esit("UW-12 E", asme.uw12_verim("Type 2", "Full"), 0.90)
esit("basınç", round(asme.basinc_mpa("9,88 bar"), 3), 0.988)
esit("aynı değer", ayni_deger("1260 mm", "1260.000 mm"), True)
esit("ondalık", asme.ondalik("0.628 MPa", ","), "0,628 MPa")

# --- kontroller
p = Proje()
p.set("mawp_ic", "1.0 MPa")
p.set("test_basinc", "1.2 MPa")
p.set("lsr", "1.0")
p.set("boy_dikis", "Type 1")
p.set("boy_rt", "Spot")
p.set("boy_e", "100")
p.set("kabuk_cap", "1500 mm ID")
k = kurallar.kontroller(p)
esit("UG-99(b) hatası", any(d == "HATA" and m == "UG-99(b)" for d, m, _ in k), True)
esit("UW-12 hatası", any(d == "HATA" and m == "Table UW-12" for d, m, _ in k), True)
esit("UG-46 hatası", any(d == "HATA" and m.startswith("UG-46") for d, m, _ in k), True)
p.nozullar = [Nozul(isaret="N1", boyut="DN50", sinif="300", flans_tipi="WN"),
              Nozul(isaret="N2", boyut="DN50", sinif="300", flans_tipi="WN")]
g = kurallar.nozul_gruplari(p)
esit("nozul gruplama", (len(g), g[0]["amac"], g[0]["adet"]), (1, "N1, N2", 2))

# --- örnek çizim + hesap uçtan uca
bel = [pdfmetin.oku(os.path.join(KLASOR, f), "cizim") for f in ("DHB-4671-01-01-1100-R4.pdf", "DHB-4671-01-01-1200-R2.pdf")]
bel.append(pdfmetin.oku(os.path.join(KLASOR, "4671-01-01_Hesap_Raporu.pdf"), "hesap"))
p = cikar.cikar(bel)
kurallar.turet(p)
for an, v in {"mawp_ic": "0.628 MPa", "mawp_dis": "FV", "sicaklik_ic": "240 °C", "mdmt": "-18 °C",
              "mdmt_basinc": "0.628 MPa", "test_basinc": "0.988 MPa", "test_tipi": "Hydro", "lsr": "1.21",
              "kabuk_malzeme": "SA-516 Gr. 70", "kabuk_kalinlik": "10 mm", "kabuk_ca": "3 mm",
              "kabuk_cap": "1260 mm ID", "kabuk_boy": "3050 mm", "boy_rt": "Full", "boy_e": "100",
              "boy_dikis": "Type 1", "kurs_sayisi": "2", "kafa_a_min": "8 mm", "kafa_a_elips": "2:1",
              "kafa_a_yer": "Top", "kafa_b_yer": "Bottom", "kafa_a_isil": "900 °C / 30 min",
              "konum": "Vertical", "tanim": "Tank", "seri_no": "4671-01-01", "kod_baski": "2025",
              "cizim_no": "DHB-4671-01-01-1100-R4, DHB-4671-01-01-1200-R2", "ayak_sayisi": "3",
              "etek": "No", "isil_islem_sicaklik": "N/A", "darbe_testi": "No - exempt per UCS-66(a)"}.items():
    esit(an, p.get(an), v)
esit("nozul sayısı", len(p.nozullar), 13)
n = {z.isaret: z for z in p.nozullar}
esit("N3 kalınlık (SCH 80)", n["N3"].kalinlik, "8.56 mm")
esit("N3 malzeme", (n["N3"].nozul_malz, n["N3"].flans_malz, n["N3"].takviye), ("SA-106 Gr. B", "SA-105N", "SA-516 Gr. 70"))
esit("N1 LWN boyun", n["N1"].nozul_malz, "SA-105N")
esit("M muayene", n["M"].muayene, True)
esit("kapak sayısı", len(p.kapaklar), 3)

with tempfile.TemporaryDirectory() as k:
    for kk, v in {"imalatci": "İMALATÇI A.Ş.", "imalatci_adres": "Kocaeli, Türkiye", "yetki_no": "1",
                  "yetki_bitis": "2027", "firma_kisa": "X", "imal_yeri": "Kocaeli", "ai_firma": "AI",
                  "ai_firma_yer": "MA"}.items():
        p.set(kk, v, "ayar")
    d = formlar.Doldurucu(p)
    dosyalar = d.yaz(k)
    import pymupdf
    metin = ""
    for x in dosyalar:
        with pymupdf.open(x) as doc:
            metin += "".join(pg.get_text() for pg in doc)
    for aranan in ("İMALATÇI A.Ş.", "SA-516 Gr. 70", "NPS 2 (DN 50)", "Type 1", "0.988 MPa (Hydro)",
                   "UW-16.1(d)", "Inspector's employer", "(07/25)", "UG-46(f)(3)", "WRC 537", "ASCE 7-22"):
        esit(f"PDF içinde '{aranan}'", aranan in metin, True)
    esit("çıktı dosyası", [os.path.basename(x) for x in dosyalar], ["MDR_4671-01-01_U-1A.pdf", "MDR_4671-01-01_U-4.pdf"])
    dosyalar = formlar.Doldurucu(p, ",").yaz(k, duzenlenebilir=True, birlestir=True)
    with pymupdf.open(dosyalar[0]) as doc:
        esit("birleşik sayfa sayısı", doc.page_count, 3)
        esit("düzenlenebilir alan", any(w.field_value == "0,628 MPa" for w in doc[0].widgets()), True)

# ---- tüm formlar (Appendix W): her form oluşmalı, ana bilgiler doğru yerde olmalı
import form_katalog  # noqa: E402

esit("form sayısı", sorted(form_katalog.FORMLAR), sorted(["U-1", "U-1A", "U-1B", "U-1P", "U-2", "U-2A", "U-3",
                                                         "U-3A", "U-3P", "U-4", "U-5", "U-5B"]))
esit("kapasite (hesap raporu)", p.get("kapasite"), "4.360 m³")
p.set("um_yetki_no", "UM-77", "ayar")
p.set("cizim_hazirlayan", "TASARIM LTD.", "elle")
REV = {"U-1": ["07/21", "07/21", "07/25"], "U-1A": ["07/21", "07/25"], "U-1P": ["07/21", "07/25"],
       "U-2": ["07/21", "07/21", "07/25"], "U-2A": ["07/21", "07/25"], "U-4": ["07/19"], "U-5": ["07/19"],
       "U-5B": ["07/25"], "U-1B": ["07/21"]}
BEKLENEN = {
    "U-1": ["SA-516 Gr. 70", "0.628 MPa", "NPS 2 (DN 50)", "UW-16.1(d)", "Type 1", "-18 °C", "Welded to shell",
            "See attached Form U-4", "2025 Edition"],
    "U-2": ["SA-516 Gr. 70", "TASARIM LTD.", "0.988 MPa (Hydro)"],
    "U-2A": ["SA-516 Gr. 70", "TASARIM LTD.", "Tank"],
    "U-3": ["4.360 m³", "UM-77", "SA-516 Gr. 70"],
    "U-3A": ["4.360 m³", "UM-77"],
    "U-3P": ["4.360 m³", "UM-77"],
    "U-1P": ["0.628 MPa", "NPS 2 (DN 50)"],
    "U-1B": ["4671-01-01"], "U-5": ["4671-01-01"], "U-5B": ["4671-01-01"], "U-4": ["UG-46(f)(3)"],
}
with tempfile.TemporaryDirectory() as k:
    import re as _re
    for f in form_katalog.FORMLAR:
        try:
            d = formlar.Doldurucu(p, ".", f)
            dosyalar = d.yaz(os.path.join(k, f))
        except Exception as e:  # noqa: BLE001
            esit(f"{f} oluştu", repr(e), "")
            continue
        with pymupdf.open(dosyalar[0]) as doc:
            metin = "".join(pg.get_text() for pg in doc)
            rev = [(_re.findall(r"\((\d\d/\d\d)\)", pg.get_text()) or ["?"])[-1] for pg in doc]
            sayfa = doc.page_count
            widget = sum(1 for pg in doc for _ in pg.widgets())
        esit(f"{f} sayfa", sayfa, form_katalog.katalog(f).sayfa_sayisi)
        esit(f"{f} düz (alan kalmadı)", widget, 0)
        if f in REV:
            esit(f"{f} revizyon", rev, REV[f])
        for aranan in ["4671-01-01"] + BEKLENEN.get(f, []):
            esit(f"{f} içinde '{aranan}'", aranan in metin, True)
    # elle değer: Form alanları sekmesinden yazılan değer formda görünmeli
    alan = next(a.ad for a in form_katalog.katalog("U-1").alanlar if "jacket closure" in a.etiket.lower())
    p.bilgiler.setdefault("elle_alanlar", {})["U-1"] = {alan: "ELLE-DEGER"}
    d = formlar.Doldurucu(p, ".", "U-1")
    with pymupdf.open(d.yaz(os.path.join(k, "elle"))[0]) as doc:
        esit("U-1 elle değer", "ELLE-DEGER" in doc[0].get_text(), True)
    p.bilgiler["elle_alanlar"] = {}

print("\nSONUÇ:", "BAŞARILI" if not hata else f"{hata} HATA")
sys.exit(1 if hata else 0)
