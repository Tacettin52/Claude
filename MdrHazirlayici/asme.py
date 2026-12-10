"""ASME BPVC VIII-1 (2025) ve ASME B36.10M / B16.5 ile ilgili tablolar ve birim yardımcıları."""
from __future__ import annotations

import re

# ---------------------------------------------------------------- Table UW-12 (birleşim verimleri)
# tip -> {Full, Spot, None}
UW12 = {
    "1": {"FULL": 1.00, "SPOT": 0.85, "NONE": 0.70},
    "2": {"FULL": 0.90, "SPOT": 0.80, "NONE": 0.65},
    "3": {"NONE": 0.60},
    "4": {"NONE": 0.55},
    "5": {"NONE": 0.50},
    "6": {"NONE": 0.45},
    "7": {"NONE": 0.45},
    "8": {"FULL": 1.00, "SPOT": 0.85, "NONE": 0.70},
}


def uw12_verim(tip: str, rt: str) -> float | None:
    t = re.sub(r"\D", "", tip or "")
    return UW12.get(t, {}).get(rt_normal(rt))


def uw12_tip_bul(verim: float, rt: str) -> str:
    """E ve RT derecesinden Table UW-12 birleşim tipini tahmin eder (Type 1 öncelikli)."""
    r = rt_normal(rt)
    for tip in ("1", "2", "3", "4", "5", "6"):
        e = UW12[tip].get(r)
        if e is not None and abs(e - verim) < 0.005:
            return f"Type {tip}"
    return ""


def rt_normal(rt: str) -> str:
    s = (rt or "").upper()
    if re.search(r"FULL|100\s*%|TAM|RT[- ]?1\b|RT[- ]?2\b", s):
        return "FULL"
    if re.search(r"SPOT|NOKTA|10\s*%|RT[- ]?3\b|PART", s):
        return "SPOT"
    if re.search(r"NONE|NO\b|YOK|N/?A|RT[- ]?4\b|^-$", s):
        return "NONE"
    return ""


# ---------------------------------------------------------------- NPS / DN
NPS_DN = [("1/2", 15), ("3/4", 20), ("1", 25), ("1-1/4", 32), ("1-1/2", 40), ("2", 50), ("2-1/2", 65),
          ("3", 80), ("3-1/2", 90), ("4", 100), ("5", 125), ("6", 150), ("8", 200), ("10", 250), ("12", 300),
          ("14", 350), ("16", 400), ("18", 450), ("20", 500), ("22", 550), ("24", 600), ("26", 650),
          ("28", 700), ("30", 750), ("32", 800), ("34", 850), ("36", 900), ("42", 1050), ("48", 1200)]
DN_NPS = {dn: nps for nps, dn in NPS_DN}
NPS_DN_SOZ = {nps: dn for nps, dn in NPS_DN}
_KESIR = {"0.5": "1/2", "0.75": "3/4", "1.25": "1-1/4", "1.5": "1-1/2", "2.5": "2-1/2", "3.5": "3-1/2",
          "1 1/4": "1-1/4", "1 1/2": "1-1/2", "2 1/2": "2-1/2", "3 1/2": "3-1/2", "½": "1/2", "¾": "3/4",
          "1½": "1-1/2", "1¼": "1-1/4", "2½": "2-1/2"}

# ASME B36.10M et kalınlıkları (mm): NPS -> {schedule: t}
SCHEDULE = {
    "1/2": {"40": 2.77, "80": 3.73, "160": 4.78, "XXS": 7.47},
    "3/4": {"40": 2.87, "80": 3.91, "160": 5.56, "XXS": 7.82},
    "1": {"40": 3.38, "80": 4.55, "160": 6.35, "XXS": 9.09},
    "1-1/4": {"40": 3.56, "80": 4.85, "160": 6.35, "XXS": 9.70},
    "1-1/2": {"40": 3.68, "80": 5.08, "160": 7.14, "XXS": 10.15},
    "2": {"40": 3.91, "80": 5.54, "160": 8.74, "XXS": 11.07},
    "2-1/2": {"40": 5.16, "80": 7.01, "160": 9.53, "XXS": 14.02},
    "3": {"40": 5.49, "80": 7.62, "160": 11.13, "XXS": 15.24},
    "4": {"40": 6.02, "80": 8.56, "120": 11.13, "160": 13.49, "XXS": 17.12},
    "5": {"40": 6.55, "80": 9.53, "120": 12.70, "160": 15.88, "XXS": 19.05},
    "6": {"40": 7.11, "80": 10.97, "120": 14.27, "160": 18.26, "XXS": 21.95},
    "8": {"20": 6.35, "30": 7.04, "40": 8.18, "60": 10.31, "80": 12.70, "100": 15.09, "120": 18.26,
          "140": 20.62, "160": 23.01, "XXS": 22.23},
    "10": {"20": 6.35, "30": 7.80, "40": 9.27, "60": 12.70, "80": 15.09, "100": 18.26, "120": 21.44,
           "140": 25.40, "160": 28.58},
    "12": {"20": 6.35, "30": 8.38, "STD": 9.53, "40": 10.31, "XS": 12.70, "60": 14.27, "80": 17.48,
           "100": 21.44, "120": 25.40, "140": 28.58, "160": 33.32},
    "14": {"10": 6.35, "20": 7.92, "30": 9.53, "40": 11.13, "XS": 12.70, "60": 15.09, "80": 19.05,
           "100": 23.83, "120": 27.79, "140": 31.75, "160": 35.71},
    "16": {"10": 6.35, "20": 7.92, "30": 9.53, "40": 12.70, "60": 16.66, "80": 21.44, "100": 26.19,
           "120": 30.96, "140": 36.53, "160": 40.49},
    "18": {"10": 6.35, "20": 7.92, "STD": 9.53, "30": 11.13, "XS": 12.70, "40": 14.27, "60": 19.05,
           "80": 23.83, "100": 29.36, "120": 34.93, "140": 39.67, "160": 45.24},
    "20": {"10": 6.35, "20": 9.53, "30": 12.70, "40": 15.09, "60": 20.62, "80": 26.19, "100": 32.54,
           "120": 38.10, "140": 44.45, "160": 50.01},
    "24": {"10": 6.35, "20": 9.53, "30": 14.27, "40": 17.48, "60": 24.61, "80": 30.96, "100": 38.89,
           "120": 46.02, "140": 52.37, "160": 59.54},
}


# ASME B36.10M boru dış çapları (mm)
NPS_OD = {"1/2": 21.3, "3/4": 26.7, "1": 33.4, "1-1/4": 42.2, "1-1/2": 48.3, "2": 60.3, "2-1/2": 73.0, "3": 88.9,
          "3-1/2": 101.6, "4": 114.3, "5": 141.3, "6": 168.3, "8": 219.1, "10": 273.1, "12": 323.8, "14": 355.6,
          "16": 406.4, "18": 457.0, "20": 508.0, "22": 559.0, "24": 610.0, "26": 660.0, "28": 711.0, "30": 762.0,
          "32": 813.0, "34": 864.0, "36": 914.0, "42": 1067.0, "48": 1219.0}


def nps_od_mm(nps: str) -> float | None:
    return NPS_OD.get(nps)


def nps_bul(metin: str) -> str:
    """'DN50', '2"', 'NPS 2', '2 in', '50 mm' (nozul boyutu) -> '2'. Bulunamazsa ''."""
    s = (metin or "").upper().replace("”", '"').replace("″", '"').replace("''", '"')
    m = re.search(r"DN\s*(\d{2,4})", s)
    if m and int(m.group(1)) in DN_NPS:
        return DN_NPS[int(m.group(1))]
    m = re.search(r"NPS\s*(\d+(?:[- ]\d/\d)?|\d/\d|[½¾]|\d[½¼])", s) or \
        re.search(r"(\d+(?:[- ]\d/\d)?|\d/\d|\d+\.\d+|[½¾]|\d[½¼])\s*(?:\"|IN\b|INCH)", s)
    if m:
        v = m.group(1).replace(" ", "-")
        v = _KESIR.get(v, _KESIR.get(m.group(1), v))
        if v.endswith(".0"):
            v = v[:-2]
        return v if v in NPS_DN_SOZ else ""
    return ""


def boyut_yaz(metin: str) -> str:
    """Table W-3 (42): nozullar NPS (DN) ile yazılır."""
    nps = nps_bul(metin)
    if nps:
        return f"NPS {nps} (DN {NPS_DN_SOZ[nps]})"
    return (metin or "").strip()


def schedule_kalinlik(nps: str, sch: str) -> float | None:
    s = (sch or "").upper().replace("SCH", "").replace(".", "").strip()
    s = {"STD": "STD", "XS": "XS", "XXS": "XXS", "40S": "40", "80S": "80"}.get(s, s)
    tablo = SCHEDULE.get(nps, {})
    if s in tablo:
        return tablo[s]
    if s == "STD" and "40" in tablo and nps not in ("12", "14", "16", "18", "20", "24"):
        return tablo["40"]
    if s == "XS" and "80" in tablo and nps not in ("12", "14", "16", "18", "20", "24"):
        return tablo["80"]
    return None


# ---------------------------------------------------------------- birimler
SAYI = r"[-−+]?\d+(?:[.,]\d+)?"

_BASINC = {"MPA": 1.0, "KPA": 0.001, "BAR": 0.1, "BARG": 0.1, "PSI": 0.00689476, "PSIG": 0.00689476,
           "KG/CM2": 0.0980665, "KGF/CM2": 0.0980665, "PA": 1e-6, "N/MM2": 1.0}


def sayi(metin: str) -> float | None:
    m = re.search(SAYI, (metin or "").replace("−", "-"))
    if not m:
        return None
    return float(m.group(0).replace(",", "."))


def basinc_mpa(metin: str) -> float | None:
    """'0,628 MPa', '9.88 bar', '91 psi' -> MPa. Birim yoksa None."""
    s = (metin or "").upper().replace("²", "2").replace(" ", "").replace("−", "-")
    m = re.search(r"(" + SAYI + r")(MPA|KPA|BARG?|PSIG?|KGF?/CM2|N/MM2|PA)\b", s)
    if not m:
        return None
    return float(m.group(1).replace(",", ".")) * _BASINC[m.group(2)]


def sicaklik_c(metin: str) -> float | None:
    s = (metin or "").upper().replace("º", "°").replace("˚", "°").replace("−", "-")
    m = re.search(r"(" + SAYI + r")\s*°?\s*([CF])\b", s)
    if not m:
        return None
    v = float(m.group(1).replace(",", "."))
    return (v - 32) / 1.8 if m.group(2) == "F" else v


def uzunluk_mm(metin: str) -> float | None:
    s = (metin or "").lower().replace("−", "-")
    m = re.search(r"(" + SAYI + r")\s*(mm|cm|m|in\.?|\"|inch)?", s)
    if not m:
        return None
    v = float(m.group(1).replace(",", "."))
    return v * {"cm": 10, "m": 1000, "in": 25.4, "in.": 25.4, '"': 25.4, "inch": 25.4}.get(m.group(2) or "mm", 1)


def ondalik(metin: str, ayirici: str) -> str:
    """Sayılardaki ondalık ayırıcıyı ayara göre yazar ('.' veya ',')."""
    if ayirici not in (".", ","):
        return metin
    diger = "," if ayirici == "." else "."
    return re.sub(r"(?<=\d)" + re.escape(diger) + r"(?=\d)", ayirici, metin or "")


# ---------------------------------------------------------------- malzeme
_MALZ = re.compile(
    r"\b(S[AB])\s*-?\s*(\d{2,4})(M?)(?![\d.,])\s*[- ]?\s*(?:(GR(?:ADE)?\.?|TYPE|TP)\s*)?"
    r"([A-Z]{0,3}\d{0,4}[A-Z]{0,2})?(?:\s*(?:CL(?:ASS)?\.?)\s*(\d))?(\s*N\b)?", re.I)

FLANS_MALZ = {"105", "181", "182", "266", "350", "694", "765", "336"}
BORU_MALZ = {"53", "106", "312", "333", "335", "358", "790", "671", "672", "691", "210", "213", "249", "334"}
LEVHA_MALZ = {"283", "285", "299", "515", "516", "537", "612", "240", "36", "203", "387", "204", "662", "841"}
CIVATA_MALZ = {"193", "194", "320", "325", "354", "540", "453"}


def malzeme_bul(metin: str) -> list[str]:
    """Metindeki ASME malzeme tanımlarını 'SA-516 Gr. 70', 'SA-105N', 'SA-240 TP304L' biçiminde döndürür."""
    sonuc = []
    for m in _MALZ.finditer(metin or ""):
        on, no, mm, anahtar, gr, cl, n = m.groups()
        on, gr, anahtar = on.upper(), (gr or "").upper(), (anahtar or "").upper()
        if gr in ("MM", "X", "THK", "T"):
            gr = ""
        yazi = f"{on}-{no}{'M' if mm else ''}"
        if gr == "N" and not n:
            gr, n = "", "N"
        if gr:
            if anahtar in ("TP", "TYPE"):
                yazi += f" TP{gr}"
            elif re.match(r"(F|LF|WP|CF|HP)\d", gr) or re.match(r"(F|LF|WP)[A-Z]*\d", gr):
                yazi += f" {gr}"
            else:
                yazi += f" Gr. {gr}"
        if cl:
            yazi += f" Cl. {cl}"
        if n:
            yazi += "N" if not gr else " N"
        if yazi not in sonuc:
            sonuc.append(yazi)
    return sonuc


def malzeme_turu(malz: str) -> str:
    m = re.match(r"S[AB]-(\d+)", malz or "")
    if not m:
        return ""
    n = m.group(1)
    if n in FLANS_MALZ:
        return "flans"
    if n in BORU_MALZ:
        return "boru"
    if n in CIVATA_MALZ:
        return "civata"
    if n in LEVHA_MALZ:
        return "levha"
    return ""


def p_no1_karbon(malz: str) -> bool:
    """UCS-56 için kaba sınıflama: P-No. 1 karbon çelikleri."""
    return bool(re.match(r"SA-(516|515|285|106|105|53|333|350|234|181|36|266)\b", malz or ""))
