"""ASME BPVC VIII-1 2025 kuralları: türetilen değerler, nozul gruplama, Remarks ve kontroller.

Her kontrol (durum, madde, mesaj) döndürür. durum: "HATA" (kodla çelişki / zorunlu bilgi yok),
"UYARI" (kontrol edilmesi gereken), "TAMAM".
"""
from __future__ import annotations

import datetime as _dt
import re

import asme
from model import ALAN_ADI, Nozul, Proje

ZORUNLU = ["imalatci", "imalatci_adres", "musteri", "kurulum_yeri", "konum", "tanim", "seri_no", "cizim_no",
           "yil", "kod_baski", "kabuk_malzeme", "kabuk_kalinlik", "kabuk_ca", "kabuk_cap", "kabuk_boy",
           "boy_dikis", "boy_rt", "boy_e", "cevre_dikis", "cevre_rt", "cevre_e", "kurs_sayisi",
           "kafa_a_malzeme", "kafa_a_min", "kafa_a_ca", "kafa_b_malzeme", "kafa_b_min", "kafa_b_ca",
           "mawp_ic", "sicaklik_ic", "mdmt", "mdmt_basinc", "test_tipi", "test_basinc",
           "yetki_no", "yetki_bitis", "firma_kisa", "imal_yeri", "ai_firma", "ai_firma_yer"]


def turet(p: Proje):
    """Boş kalan alanları kurallarla doldurur (kaynak = 'kural ...')."""
    def k(an, v, neden):
        if not p.get(an) and v:
            p.set(an, v, f"kural: {neden}")

    k("yil", str(_dt.date.today().year), "bu yıl")
    k("crn", "N/A", "Kanada kaydı yok")
    k("nb_no", "N/A", "NB kaydı belirtilmemiş")
    k("code_case", "None", "çizim/hesapta Code Case yok")
    k("ozel_servis", "None", "özel servis belirtilmemiş")
    k("proof_test", "N/A", "UG-101 proof test yok")
    k("kismi_rapor", "None", "kısmi data raporu yok")
    k("yetki_tipi", "U", "U sertifikası")
    # dikiş verimi <-> RT <-> tip (Table UW-12)
    for on in ("boy", "cevre"):
        rt, e, tip = p.get(f"{on}_rt"), asme.sayi(p.get(f"{on}_e")), p.get(f"{on}_dikis")
        if e and e > 1.0001:
            e /= 100
        if not rt and e:
            for r in ("FULL", "SPOT", "NONE"):
                if asme.uw12_tip_bul(e, r):
                    k(f"{on}_rt", r.title(), f"E={e:g} -> Table UW-12")
                    break
        if not tip and e and p.get(f"{on}_rt"):
            k(f"{on}_dikis", asme.uw12_tip_bul(e, p.get(f"{on}_rt")), "E ve RT'den Table UW-12")
        if not p.get(f"{on}_e") and p.get(f"{on}_rt") and tip:
            v = asme.uw12_verim(tip, p.get(f"{on}_rt"))
            if v:
                k(f"{on}_e", f"{v * 100:g}", "Table UW-12")
    k("kurs_sayisi", "1", "varsayılan; çizimden kontrol edin")
    for ab in ("a", "b"):
        k(f"kafa_{ab}_ca", p.get("kabuk_ca"), "gövde korozyon payı")
        k(f"kafa_{ab}_malzeme", p.get(f"kafa_{'b' if ab == 'a' else 'a'}_malzeme"), "diğer kafa")
        if p.get(f"kafa_{ab}_malzeme"):
            # iç basınçta bombeli kafada basınç iç (konkav) taraftadır
            if p.get(f"kafa_{ab}_duz"):
                pass
            elif p.get("mawp_ic"):
                k(f"kafa_{ab}_konkav", "Yes", "iç basınç konkav tarafta")
                k(f"kafa_{ab}_konveks", "-", "iç basınç")
            k(f"kafa_{ab}_kat_tip", "-", "tek parça (dikişsiz) kafa varsayıldı")
            k(f"kafa_{ab}_kat_rt", "-", "dikişsiz kafa")
            k(f"kafa_{ab}_kat_e", "-", "dikişsiz kafa")
            k(f"kafa_{ab}_isil", "-", "kafa ısıl işlemi belirtilmemiş")
    k("isil_islem_sicaklik", "N/A", "PWHT belirtilmemiş")
    k("isil_islem_sure", "N/A", "PWHT belirtilmemiş")
    k("mdmt_basinc", p.get("mawp_ic"), "MDMT, MAWP'de")
    k("sicaklik_dis", p.get("sicaklik_ic") if p.get("mawp_dis") else "", "iç sıcaklıkla aynı")
    k("mawp_dis", "N/A", "dış basınç tasarımı yok")
    if not p.get("sicaklik_dis"):
        k("sicaklik_dis", "N/A", "dış basınç yok")
    k("test_tipi", "Hydro" if p.get("test_basinc") else "", "")
    k("test_konumu", "Horizontal" if p.get("konum") == "Horizontal" else "", "yatay kap yatay test edilir")
    k("kulak_sayisi", "-", "")
    k("ayak_sayisi", "-", "")
    k("diger_destek", "-", "")
    k("etek", "No", "")
    for n in p.nozullar:
        if not n.ca:
            n.ca = p.get("kabuk_ca")


# ---------------------------------------------------------------- nozullar
def nozul_tipi(n: Nozul) -> str:
    """Table W-3 (43) kısaltmaları: 'Cl. 300 lwn.' gibi."""
    if n.tip:
        return n.tip
    parca = []
    if n.sinif:
        parca.append(f"Cl. {n.sinif}")
    ft = (n.flans_tipi or "").upper()
    kisa = {"WN": "wn", "LWN": "lwn", "SO": "so", "SW": "sw", "LJ": "lap jnt.", "BL": "blind", "BLIND": "blind",
            "THR": "thrd.", "THREADED": "thrd.", "NPT": "thrd.", "COUPLING": "cplg.", "HALF COUPLING": "cplg."}.get(ft, ft.lower())
    if kisa:
        parca.append(kisa)
    if n.yuzey:
        parca.append(n.yuzey)
    if not parca and not n.flans_malz:
        parca.append("w.e.")
    return " ".join(parca)


def nozul_gruplari(p: Proje) -> list[dict]:
    """Aynı verili nozulları bir satırda toplar (U-1A satır 10)."""
    gruplar: list[dict] = []
    for n in p.nozullar:
        boyut = (n.boyut.strip() + " ID") if n.muayene and not asme.nps_bul(n.boyut) and "ID" not in n.boyut.upper() \
            else asme.boyut_yaz(n.boyut)
        anahtar = (boyut, nozul_tipi(n), n.nozul_malz, n.flans_malz, n.kalinlik, n.ca, n.takviye,
                   n.baglanti_nozul, n.baglanti_flans, n.yer if n.muayene else "", n.muayene)
        for g in gruplar:
            if g["anahtar"] == anahtar:
                g["isaretler"].append(n.isaret)
                g["adet"] += _adet(n)
                if n.amac and n.amac not in g["amaclar"]:
                    g["amaclar"].append(n.amac)
                break
        else:
            gruplar.append({"anahtar": anahtar, "isaretler": [n.isaret], "adet": _adet(n),
                            "amaclar": [n.amac] if n.amac else [], "boyut": boyut, "tip": nozul_tipi(n), "sinif": n.sinif,
                            "nozul_malz": n.nozul_malz, "flans_malz": n.flans_malz, "kalinlik": n.kalinlik,
                            "ca": n.ca, "takviye": n.takviye, "baglanti_nozul": n.baglanti_nozul,
                            "baglanti_flans": n.baglanti_flans, "yer": n.yer if n.muayene else "",
                            "muayene": n.muayene, "ozel_tip": bool(n.tip) or not (n.sinif or n.flans_tipi)})
    for g in gruplar:
        isa = ", ".join(g["isaretler"])
        amac = g["amaclar"][0] if len(g["amaclar"]) == 1 else ""
        if amac.isupper() and len(amac) > 3:
            amac = amac.capitalize()
        g["amac"] = isa + (f" {amac}" if amac else "")
        if g["muayene"] and not g["yer"]:
            g["yer"] = "Shell"
    return gruplar


def _adet(n: Nozul) -> int:
    try:
        return max(1, int(re.sub(r"\D", "", n.adet) or 1))
    except ValueError:
        return 1


# ---------------------------------------------------------------- Remarks (U-4)
def otomatik_notlar(p: Proje) -> list[list[str]]:
    """Table W-3 (38), (39), (53), UG-46 ve hesap raporundan gelen açıklamalar. [madde, metin]"""
    n: list[list[str]] = []
    # nozul ayrıntıları (Satır 10)
    siniflar: dict[str, list[str]] = {}
    tipler: dict[str, list[str]] = {}
    for z in p.nozullar:
        if z.sinif:
            siniflar.setdefault(z.sinif, []).append(z.isaret)
        t = " ".join(x for x in (z.flans_tipi, z.yuzey) if x)
        if t:
            tipler.setdefault(t, []).append(z.isaret)
    if siniflar:
        n.append(["Line 10", "Flange ratings: " + "; ".join(f"{', '.join(v)}: Class {k}" for k, v in siniflar.items()) + "."])
    if tipler:
        n.append(["Line 10", "Flange types: " + "; ".join(f"{', '.join(v)}: {k}" for k, v in tipler.items()) + "."])
    if p.bilgiler.get("cat_cd"):
        n.append(["Line 10", p.bilgiler["cat_cd"]])
    # (38) darbe testi
    dt = p.get("darbe_testi")
    if dt:
        if dt.lower().startswith("no"):
            neden = dt.split("-", 1)[1].strip() if "-" in dt else "exempt per UCS-66"
            n.append(["Line 12", f"Impact testing: No. The vessel is {neden.replace('exempt', 'exempt from impact testing')}."
                      .replace("exempt from impact testing from impact testing", "exempt from impact testing")])
        else:
            n.append(["Line 12", f"Impact testing: {dt}."])
    # (39) dikey test
    if p.get("test_konumu").lower().startswith("vert"):
        n.append(["Line 9", "The vessel was pressure tested in the vertical position."])
    # UG-46 muayene açıklığı
    mu = [z for z in p.nozullar if z.muayene]
    cap = asme.uzunluk_mm(p.get("kabuk_cap"))
    if mu and cap:
        par = "UG-46(f)(3)" if cap > 900 else "UG-46(f)(2)" if cap >= 450 else "UG-46(f)(1)"
        n.append(["Line 12", f"{', '.join(z.isaret for z in mu)} designated as inspection opening per {par}."])
    # (53) basınç tutan kapaklar ve cıvatalar
    for k in p.kapaklar:
        n.append(["Line 12", k])
    for t in p.bilgiler.get("hesap_notlari", []):
        n.append(["Line 12", t])
    if p.bilgiler.get("rt_isareti"):
        n.append(["Line 7", f"Radiography marking per UG-116(e): {p.bilgiler['rt_isareti']}."])
    cikarilan = set(p.bilgiler.get("cikarilan_notlar", []))
    return [x for x in n if x[1] not in cikarilan]


# ---------------------------------------------------------------- kontroller
def kontroller(p: Proje) -> list[tuple[str, str, str]]:
    s: list[tuple[str, str, str]] = []

    def ekle(durum, madde, mesaj):
        s.append((durum, madde, mesaj))

    for an in ZORUNLU:
        if not p.get(an):
            ekle("HATA", "UG-120 / W-3" + (f" {_w3(an)}" if _w3(an) else ""), f"Boş: {ALAN_ADI[an]}")
    for m in p.bilgiler.get("okuma_mesajlari", []):
        ekle("TAMAM" if m.startswith("COMPRESS nozul listesi") else "UYARI", "Okuma", m)
    for an, d in p.alanlar.items():
        if d.uyari and an in ALAN_ADI:
            ekle("UYARI", "Çizim/hesap", f"{ALAN_ADI[an]}: {d.uyari}")

    tanim = (p.get("tanim") + " " + p.get("ozel_servis")).lower()
    if re.search(r"exchanger|jacket|kettle|eşanj|ceket", tanim):
        ekle("HATA", "UG-120(a) / U-1A", "Form U-1A yalnız tek hazneli kaplar içindir; çok hazneli / ceketli / "
             "eşanjör için Form U-1 (ve U-5) gerekir.")
    if p.get("kod_baski") and p.get("kod_baski") != "2025":
        ekle("UYARI", "W-3 (13)", f"Kod baskısı {p.get('kod_baski')} - ASME VIII-1 2025 ile yapıldıysa düzeltin.")

    # malzeme gösterimi (20)
    for an in ("kabuk_malzeme", "kafa_a_malzeme", "kafa_b_malzeme"):
        v = p.get(an)
        if v and not re.match(r"S[AB]-\d", v) and "Code Case" not in v:
            ekle("UYARI", "W-3 (20)", f"{ALAN_ADI[an]} ASME gösterimi değil ('SA-516 Gr. 70' gibi): {v}")

    # kalınlıklar
    ca = asme.uzunluk_mm(p.get("kabuk_ca")) or 0.0
    tn = asme.uzunluk_mm(p.get("kabuk_kalinlik"))
    if tn is not None and tn - ca < 1.5:
        ekle("HATA", "UG-16(b)", f"Gövde kalınlığı korozyon payı hariç 1.5 mm'den az ({tn - ca:g} mm).")
    for ab in ("a", "b"):
        km = asme.uzunluk_mm(p.get(f"kafa_{ab}_min"))
        kca = asme.uzunluk_mm(p.get(f"kafa_{ab}_ca")) or 0.0
        if km is not None and km - kca < 1.5:
            ekle("HATA", "UG-16(b)", f"Kafa ({ab}) min. kalınlığı korozyon payı hariç 1.5 mm'den az.")
        if "nominal" in p.alanlar[f"kafa_{ab}_min"].kaynak:
            ekle("UYARI", "W-3 (28)", f"Kafa ({ab}) için şekillendirme SONRASI minimum kalınlık yazılmalı; "
                 "bulunan değer nominal olabilir.")
    if tn and tn > 32 and asme.p_no1_karbon(p.get("kabuk_malzeme")) and p.get("isil_islem_sicaklik") in ("", "N/A", "-"):
        ekle("UYARI", "UCS-56", f"Gövde {tn:g} mm (>32 mm) P-No.1: PWHT gerekebilir (38 mm üstü zorunlu, "
             "32-38 mm arası 95 °C ön ısıtma şartıyla muaf). PWHT bilgisini kontrol edin.")

    # dikiş verimleri (23)-(26)
    for on, ad in (("boy", "Boyuna"), ("cevre", "Çevresel")):
        tip, rt, e = p.get(f"{on}_dikis"), p.get(f"{on}_rt"), asme.sayi(p.get(f"{on}_e"))
        if tip and not re.match(r"(?i)type\s*[1-8]$|^[SEW]$", tip):
            ekle("UYARI", "W-3 (23)/(25)", f"{ad} dikiş tipi Table UW-12'ye göre 'Type 1..8' (dikişsizse S/E/W) "
                 f"yazılmalı: '{tip}'")
        if tip and rt and e is not None:
            beklenen = asme.uw12_verim(tip, rt)
            e = e / 100 if e > 1.0001 else e
            if beklenen is None and re.match(r"(?i)type", tip):
                ekle("HATA", "Table UW-12", f"{ad} dikiş: {tip} için '{rt}' radyografi derecesi Table UW-12'de yok.")
            elif beklenen is not None and abs(beklenen - e) > 0.005:
                ekle("HATA", "Table UW-12", f"{ad} dikiş: {tip} + {rt} RT için E = {beklenen:g} olmalı, "
                     f"yazılan {e:g}.")
    if p.get("ozel_servis").lower().startswith("lethal") and asme.rt_normal(p.get("boy_rt")) != "FULL":
        ekle("HATA", "UW-2(a) / UW-11(a)", "Öldürücü (lethal) serviste tüm kaynaklar tam radyografi gerektirir.")

    # basınçlar (35)-(39)
    mawp = asme.basinc_mpa(p.get("mawp_ic"))
    tp = asme.basinc_mpa(p.get("test_basinc"))
    pd = asme.basinc_mpa(p.get("tasarim_basinc"))
    if p.get("mawp_ic") and mawp is None:
        ekle("UYARI", "W-1(f)", "MAWP'de birim okunamadı (MPa, bar, psi...).")
    if mawp and pd and mawp + 1e-9 < pd:
        ekle("HATA", "UG-98", f"MAWP ({p.get('mawp_ic')}) tasarım basıncından ({p.get('tasarim_basinc')}) küçük olamaz.")
    if mawp and tp:
        lsr = asme.sayi(p.get("lsr")) or 1.0
        hidro = not p.get("test_tipi").lower().startswith("pneu")
        kat = 1.3 if hidro else 1.1
        alt = kat * mawp * lsr
        par = "UG-99(b)" if hidro else "UG-100(b)"
        if tp + 1e-6 < alt * 0.995:
            ekle("HATA", par, f"Test basıncı {p.get('test_basinc')} < {kat} × MAWP × LSR = {alt:.3f} MPa "
                 f"(LSR={lsr:g}{'' if p.get('lsr') else ' varsayıldı'}).")
        else:
            ekle("TAMAM", par, f"Test basıncı {tp:.3f} MPa ≥ {kat} × MAWP × LSR = {alt:.3f} MPa "
                 f"(LSR={lsr:g}{'' if p.get('lsr') else ', hesapta bulunamadı - 1 alındı'}).")
        if hidro and tp > 1.5 * 1.3 * mawp * lsr:
            ekle("UYARI", "UG-99(d)", "Test basıncı çok yüksek; aşırı gerilme / kalıcı şekil değişimi kontrolü yapın.")
    if not p.get("darbe_testi"):
        ekle("UYARI", "W-3 (38)", "Darbe testi (yapıldı mı / muafiyet paragrafı, ör. UCS-66) bilgisi yok; "
             "Remarks'a yazılmalı.")

    # nozullar (41)-(50)
    if not p.nozullar:
        ekle("HATA", "W-3 (41)", "Hiç nozul / açıklık bulunamadı. Tüm açıklıklar listelenmeli.")
    for n in p.nozullar:
        eksik = [ad for ad, v in (("boyut", n.boyut), ("nozul malzemesi", n.nozul_malz), ("kalınlık", n.kalinlik)) if not v]
        if eksik:
            ekle("UYARI", "W-3 (42)-(46)", f"Nozul {n.isaret}: eksik {', '.join(eksik)}.")
        if n.boyut and not n.muayene and not asme.nps_bul(n.boyut):
            ekle("UYARI", "W-3 (42)", f"Nozul {n.isaret}: boyut NPS (DN) olarak yazılmalı ('{n.boyut}').")
    detaysiz = [n.isaret for n in p.nozullar if not n.baglanti_nozul]
    if detaysiz:
        ekle("UYARI", "W-3 (48)", f"Nozul bağlantı detayı (ör. UW-16.1 skeç no) yok: {', '.join(detaysiz)}. "
             "'Nozullar' sekmesinden girin.")
    # UG-46 muayene açıklığı
    cap = asme.uzunluk_mm(p.get("kabuk_cap"))
    mu = [z for z in p.nozullar if z.muayene]
    if cap and cap > 900 and not mu:
        ekle("HATA", "UG-46(f)(3)", f"İç çap {cap:g} mm > 900 mm: adam deliği (manhole) gerekli; muayene açıklığı işaretli nozul yok.")
    elif cap and 300 < cap <= 900 and not mu:
        ekle("UYARI", "UG-46(f)", "Muayene açıklığı işaretlenmemiş (manhole / handhole / tapalı açıklık).")
    for z in mu:
        nps = asme.nps_bul(z.boyut)
        if nps:   # NPS: iç çap = boru dış çapı - 2 x kalınlık (B36.10 dış çap)
            od = asme.nps_od_mm(nps)
            t = asme.uzunluk_mm(z.kalinlik) or 0
            d = od - 2 * t if od else None
        else:
            d = asme.uzunluk_mm(z.boyut)
        if cap and cap > 900 and d and d < 400 and not re.search(r"x|×", z.boyut):
            ekle("HATA", "UG-46(g)(1)", f"{z.isaret}: dairesel adam deliği iç çapı en az 400 mm olmalı ({d:g} mm).")
    # (53) kapaklar
    if any(re.search(r"(?i)blind|cover|kapak", (n.tip + n.flans_tipi + n.amac)) for n in p.nozullar) and not p.kapaklar:
        ekle("UYARI", "W-3 (53)", "Basınç tutan kapak ve cıvata/somun bilgileri (malzeme, ölçü, diş) Remarks'a yazılmalı.")
    # (10) çizim revizyonu
    if p.get("cizim_no") and not re.search(r"(?i)R(?:EV)?\.?\s*[-_]?\s*[0-9A-Z]{1,2}\b", p.get("cizim_no")):
        ekle("UYARI", "W-3 (10)", "Çizim numaralarında revizyon bulunamadı (revizyon dahil yazılmalı).")
    # (16)/(17)
    if p.alanlar["kurs_sayisi"].kaynak.startswith("kural"):
        ekle("UYARI", "W-3 (16)", "Kurs sayısı çizimden okunamadı, 1 varsayıldı.")
    if not s or all(d != "HATA" for d, _, _ in s):
        ekle("TAMAM", "UG-120", "Zorunlu alanlar dolu.")
    return s


def _w3(an: str) -> str:
    from model import W3
    return W3.get(an, "")
