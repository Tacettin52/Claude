"""Çizim ve hesap raporu PDF'lerinden MDR verilerini çıkarır.

Öncelik: çizim > hesap (kullanıcı isteği: "her zaman çizime uy"). Hesaptaki farklı değer
alanın yanında uyarı olarak gösterilir. Etiketler İngilizce ve Türkçe aranır; hesap raporu
için PV Elite / COMPRESS tipi "Etiket ..... değer birim" satırları desteklenir.
"""
from __future__ import annotations

import os
import re

import asme
import compress
import pdfmetin
from model import Nozul, Proje
from pdfmetin import Belge, Satir, sade

S = asme.SAYI
BAS = r"(?:MPA|KPA|BARG?|BAR\s*\(G\)|PSIG?|KGF?/CM2|KG/CM²|N/MM2)"
SIC = r"°?\s*[CF]\b"
UZ = r"(?:MM|M|IN\.?|\"|INCH)"


# ---------------------------------------------------------------- etiket -> değer
def _deger_sonra(satir: Satir, desen: re.Pattern, birim: str | None) -> str | None:
    """Satırda etiketi bulur, etiketten sonraki (aynı hücrede ya da sonraki hücrelerde) değeri döndürür."""
    hucreler = [sade(h.metin) for h in satir.hucreler]
    for i, h in enumerate(hucreler):
        m = desen.search(h)
        if not m:
            continue
        aday = [h[m.end():]] + hucreler[i + 1:i + 4]
        metin = " ".join(a for a in aday).strip(" :=.\t")
        if birim is None:
            ilk = re.split(r"\s{2,}", " ".join(a.strip(" :=") for a in aday if a.strip(" :=")))
            return ilk[0].strip() if ilk and ilk[0].strip() else None
        v = re.search(r"(" + S + r")\s*(" + birim + r")", metin)
        if v:
            return f"{v.group(1)} {v.group(2)}"
    return None


def _ara(belgeler: list[Belge], desenler: list[str], birim: str | None, haric: str | None = None):
    """İlk eşleşen (değer, kaynak). desenler sırayla denenir."""
    for d in desenler:
        rx = re.compile(d)
        hx = re.compile(haric) if haric else None
        for b in belgeler:
            for s in b.satirlar:
                if hx and hx.search(sade(s.metin)):
                    continue
                v = _deger_sonra(s, rx, birim)
                if v:
                    return v, b.kaynak(s.sayfa)
    return None, None


def _birim_duzelt(v: str) -> str:
    v = re.sub(r"\s+", " ", v).strip()
    v = re.sub(r"(?i)\bMPA\b", "MPa", v)
    v = re.sub(r"(?i)\bKPA\b", "kPa", v)
    v = re.sub(r"(?i)\bBAR\s*\(G\)|\bBARG\b", "bar(g)", v)
    v = re.sub(r"(?i)\bBAR\b", "bar", v)
    v = re.sub(r"(?i)\bPSIG\b", "psig", v)
    v = re.sub(r"(?i)\bPSI\b", "psi", v)
    v = re.sub(r"(?i)\bKGF?/CM[2²]", "kg/cm²", v)
    v = re.sub(r"(?i)\bMM\b", "mm", v)
    v = re.sub(r"(" + S + r")\s*°?\s*C\b", r"\1 °C", v)
    v = re.sub(r"(" + S + r")\s*°?\s*F\b", r"\1 °F", v)
    v = v.replace("−", "-")
    return v


# Etiket desenleri (sade() ile büyük harfe çevrilmiş ve Türkçe harfleri sadeleştirilmiş metin üzerinde)
DIS = r"EXT(?:ERNAL|\.)|DIS\b|VAC"
D_MAWP_IC = [r"\bM\.?A\.?W\.?P\.?\b(?!.*(?:" + DIS + r"))(?:\s*\(?(?:INT(?:ERNAL|\.)?|IC)\)?)?",
             r"MAX(?:IMUM|\.)?\s*ALLOW(?:ABLE|\.)?\s*WORKING\s*PRESS(?:URE|\.)?(?!.*(?:" + DIS + r"))",
             r"(?:MAKS(?:IMUM|\.)?|EN YUKSEK)\s*(?:IZIN VERILEN\s*)?CALISMA\s*BASINCI"]
D_MAWP_DIS = [r"(?:EXT(?:ERNAL|\.)?|DIS)\s*(?:M\.?A\.?W\.?P|MAX(?:IMUM|\.)?\s*ALLOW(?:ABLE|\.)?\s*WORKING\s*PRESS)",
              r"M\.?A\.?W\.?P\.?\s*\(?(?:EXT(?:ERNAL|\.)?|DIS)\)?"]
D_TASARIM_P = [r"(?:INT(?:ERNAL|\.)?\s*)?DESIGN\s*PRESS(?:URE|\.)?(?!.*(?:" + DIS + r"))",
               r"(?:IC\s*)?TASARIM\s*BASINCI", r"DIZAYN\s*BASINCI"]
D_TASARIM_P_DIS = [r"(?:EXT(?:ERNAL|\.)?|DIS)\s*DESIGN\s*PRESS(?:URE)?", r"DESIGN\s*PRESS(?:URE)?\s*\(?(?:EXT|VAC)",
                   r"DIS\s*TASARIM\s*BASINCI"]
D_TASARIM_T = [r"(?:INT(?:ERNAL|\.)?\s*)?DESIGN\s*TEMP(?:ERATURE|\.)?(?!.*(?:" + DIS + r"))",
               r"TASARIM\s*SICAKLIGI", r"DIZAYN\s*SICAKLIGI"]
D_TASARIM_T_DIS = [r"(?:EXT(?:ERNAL|\.)?|DIS)\s*DESIGN\s*TEMP(?:ERATURE)?"]
D_MDMT = [r"(?:REQUIRED\s*)?MIN(?:IMUM|\.)?\s*DESIGN\s*METAL\s*TEMP(?:ERATURE|\.)?(?!.*(?:COMPUTED|WARMEST))",
          r"\bM\.?D\.?M\.?T\.?\b(?!.*(?:COMPUTED|WARMEST|RATING))", r"MIN(?:IMUM|\.)?\s*TASARIM\s*METAL\s*SICAKLIGI"]
D_HIDRO = [r"HYDRO(?:STATIC)?\.?\s*TEST\s*PRESS(?:URE|\.)?(?:\s*\(?(?:AT\s*)?TOP\)?)?",
           r"HIDRO(?:STATIK)?\s*TEST\s*BASINCI", r"\bTEST\s*PRESS(?:URE)?\b", r"TEST\s*BASINCI"]
D_PNOMATIK = [r"PNEUMATIC\s*TEST\s*PRESS(?:URE)?", r"PNOMATIK\s*TEST\s*BASINCI"]
D_CA = [r"CORR(?:OSION|\.)?\s*ALLOW(?:ANCE|\.)?", r"\bC\.\s*A\.?\s*[:=]", r"KOROZYON\s*PAYI"]
D_ID = [r"INSIDE\s*DIA(?:METER|\.)?", r"\bI\.\s*D\.?\s*[:=]", r"DIAMETER\s*SPEC", r"IC\s*CAP", r"SHELL\s*I\.?D\.?"]
D_OD = [r"OUTSIDE\s*DIA(?:METER|\.)?", r"DIS\s*CAP"]
D_TT = [r"TAN(?:GENT|\.)?\s*(?:TO|-)\s*TAN(?:GENT|\.)?(?:\s*LENGTH)?", r"\bT\s*/\s*T\b(?:\s*LENGTH)?",
        r"SHELL\s*LENGTH", r"GOVDE\s*BOYU", r"VESSEL\s*DESIGN\s*LENGTH,?\s*TANGENT\s*TO\s*TANGENT"]
D_LSR = [r"(?:LOWEST\s*)?STRESS\s*RATIO(?:\s*\(LSR\))?", r"\bL\.?S\.?R\.?\b", r"GERILME\s*ORANI"]
D_EDITION = r"ASME\s*(?:BPVC\s*)?(?:SEC(?:TION|T)?\.?\s*)?VIII\s*,?\s*DIV(?:ISION|\.)?\s*\.?\s*1\s*[,/-]?\s*(?:(?:ED(?:ITION|\.)?|BASKI)\s*)?\(?(20\d\d)"
D_EDITION2 = r"\b(20\d\d)\s*(?:ED(?:ITION|\.)?|BASKI)"


def _ilk(belgeler, desenler, birim, haric=None):
    v, k = _ara(belgeler, desenler, birim, haric)
    return (_birim_duzelt(v), k) if v else (None, None)


# ---------------------------------------------------------------- nozul tablosu
BASLIK = {
    "isaret": r"^(?:NOZZLE\s*)?(?:MARK|TAG|NOZ(?:ZLE)?\.?(?:\s*NO\.?)?|ISARET|NOZUL|SEMBOL|REF\.?)$|^MARK\b",
    "adet": r"^(?:QTY|QUANTITY|ADET|NO\.?\s*OFF?)$",
    "boyut": r"^(?:SIZE|NOM(?:INAL|\.)?\s*SIZE|DN|NPS|BOYUT|CAP|ANMA\s*CAPI|DIA(?:METER)?)\b",
    "sinif": r"^(?:RATING|CLASS|CL\.?|SINIF|PN|PRESS\.?\s*RATING|FLG\.?\s*RATING)\b",
    "yuzey": r"^(?:FACING|FACE|FLANGE\s*FACE|YUZEY|FLANS\s*YUZEYI)\b",
    "tip": r"^(?:TYPE|FLANGE\s*TYPE|FLG\.?\s*TYPE|TIP|FLANS\s*TIPI|CONN\.?\s*TYPE)\b",
    "amac": r"^(?:SERVICE|PURPOSE|DESCRIPTION|DESC\.?|ACIKLAMA|SERVIS|KULLANIM|FUNCTION|NAME)\b",
    "sch": r"^(?:SCH(?:EDULE|\.)?|THK|THICK(?:NESS)?|WALL|NECK\s*THK|KALINLIK|ET\s*KALINLIGI|T\b)",
    "malzeme": r"^(?:MATERIAL|MAT\'?L|MALZEME|NECK\s*MAT)",
    "flans_malz": r"^(?:FLANGE\s*MAT(?:ERIAL|\'L)?|FLANS\s*MALZ)",
    "takviye": r"^(?:PAD|RE-?PAD|REINF(?:ORCEMENT|\.)?|TAKVIYE)",
    "detay": r"^(?:DETAIL|DET\.?|WELD\s*DET(?:AIL)?|DETAY|UW-16)",
    "yer": r"^(?:LOCATION|LOC\.?|ORIENT(?:ATION)?|YER|KONUM)\b",
}
ISARET = re.compile(r"^(?:[A-Z]{1,3}\d{0,2}[A-Z]?)(?:\s*[,/&-]\s*[A-Z]{0,3}\d{1,2}[A-Z]?)*$")
MUAYENE = re.compile(r"MAN\s*HOLE|MANWAY|MANHOLE|HAND\s*HOLE|INSPECTION|ADAM\s*DELIGI|MUAYENE|EL\s*DELIGI|\bMH\d*\b")


def _baslik_sutunlari(s: Satir) -> dict[str, tuple[float, float]] | None:
    """Satırda nozul tablosu başlığı arar. Aynı satırda başka tablolar olabileceği için
    'işaret' sütunundan başlayıp sağa doğru, aralarında büyük boşluk olmayan başlık hücrelerini toplar."""
    hucre_anahtar = []
    for h in s.hucreler:
        t = sade(h.metin).strip(" .:")
        k = next((k for k, d in BASLIK.items() if re.search(d, t)), None)
        hucre_anahtar.append((h, k))
    for i, (h, k) in enumerate(hucre_anahtar):
        if k != "isaret":
            continue
        sut = {"isaret": (h.x0, h.x1)}
        son = h.x1
        for h2, k2 in hucre_anahtar[i + 1:]:
            if h2.x0 - son > 160 or k2 == "isaret":
                break
            if k2 and k2 not in sut:
                sut[k2] = (h2.x0, h2.x1)
                son = h2.x1
        if "boyut" in sut and len(sut) >= 3:
            return sut
    return None


def _hucre_sutun(h, sut: dict[str, tuple[float, float]]) -> str | None:
    """Hücreyi en çok örtüşen (yoksa en yakın) başlık sütununa atar."""
    en, en_d = None, 1e9
    hc = (h.x0 + h.x1) / 2
    for k, (a, b) in sut.items():
        ort = min(h.x1, b) - max(h.x0, a)
        d = -ort if ort > 0 else min(abs(hc - a), abs(hc - b), abs(hc - (a + b) / 2))
        if d < en_d:
            en, en_d = k, d
    return en


def nozul_tablosu(belgeler: list[Belge]) -> list[Nozul]:
    nozullar: list[Nozul] = []
    gorulen = set()
    for b in belgeler:
        satirlar = sorted(b.satirlar, key=lambda s: (s.sayfa, s.y))
        i = 0
        while i < len(satirlar):
            sut = _baslik_sutunlari(satirlar[i])
            if not sut:
                i += 1
                continue
            bas = satirlar[i]
            bos = 0
            j = i + 1
            while j < len(satirlar) and satirlar[j].sayfa == bas.sayfa and bos < 3:
                s = satirlar[j]
                j += 1
                if s.y < bas.y or s.y - bas.y > 1200:
                    break
                deger: dict[str, str] = {}
                xa = min(a for a, _ in sut.values()) - 15
                xb = max(b for _, b in sut.values()) + 80
                for h in s.hucreler:
                    if h.x1 < xa or h.x0 > xb:
                        continue
                    k = _hucre_sutun(h, sut)
                    if k:
                        deger[k] = (deger.get(k, "") + " " + h.metin).strip()
                isa = sade(deger.get("isaret", "")).replace(" ", "")
                if not isa or not ISARET.match(isa) or not deger.get("boyut"):
                    bos += 1
                    continue
                bos = 0
                if (b.ad, isa) in gorulen:
                    continue
                gorulen.add((b.ad, isa))
                nozullar.append(_nozul_yap(isa, deger, b.kaynak(s.sayfa)))
            i = j
    return nozullar


def _nozul_yap(isaret: str, d: dict[str, str], kaynak: str) -> Nozul:
    n = Nozul(isaret=isaret, kaynak=kaynak)
    n.adet = str(len(re.split(r"[,/&]", isaret))) if not d.get("adet") else re.sub(r"\D", "", d["adet"]) or "1"
    amac = d.get("amac", "")
    n.amac = amac.strip()
    hepsi = sade(" ".join(d.values()))
    n.muayene = bool(MUAYENE.search(hepsi)) or isaret.startswith(("M", "MH")) and "MANHOLE" in hepsi
    boy = d.get("boyut", "")
    n.boyut = boy
    m = re.search(r"(?:CL(?:ASS)?\.?\s*|#\s*)?(\d{3,4})\s*(?:#|LB|CL)?", sade(d.get("sinif", "")))
    if m:
        n.sinif = m.group(1)
    else:
        m = re.search(r"(?:CL(?:ASS)?\.?\s*|#)(\d{3,4})|(\d{3,4})\s*(?:#|LBS?)", hepsi)
        if m:
            n.sinif = m.group(1) or m.group(2)
    yz = re.search(r"\b(RF|FF|RTJ|TG|MFM|LJ)\b", sade(d.get("yuzey", "") + " " + d.get("tip", "")))
    if yz:
        n.yuzey = yz.group(1)
    tp = re.search(r"\b(LWN|WN|SO|SW|BL(?:IND)?|LJ|THR(?:EADED)?|NPT|WNRF|SORF|PAD\s*TYPE|COUPLING|HALF\s*COUPLING)\b",
                   sade(d.get("tip", "") + " " + d.get("amac", "")))
    if tp:
        n.flans_tipi = tp.group(1).replace("WNRF", "WN").replace("SORF", "SO")
    # kalınlık: doğrudan mm ya da schedule
    sch = sade(d.get("sch", ""))
    nps = asme.nps_bul(boy)
    m = re.search(r"(" + S + r")\s*(MM)?\b", sch)
    if re.search(r"SCH|STD|XXS|\bXS\b|\b(40|80|160)S?\b", sch) and nps:
        sm = re.search(r"(XXS|XS|STD|\d{2,3}S?)", sch.replace("SCH", ""))
        t = asme.schedule_kalinlik(nps, sm.group(1)) if sm else None
        n.kalinlik = f"{t:.2f} mm" if t else sch
    elif m:
        n.kalinlik = f"{m.group(1).replace(',', '.')} mm"
    malz = asme.malzeme_bul(d.get("malzeme", ""))
    fmalz = asme.malzeme_bul(d.get("flans_malz", ""))
    for x in malz:
        tur = asme.malzeme_turu(x)
        if tur == "flans" and not fmalz:
            fmalz = [x]
        elif not n.nozul_malz:
            n.nozul_malz = x
    if fmalz:
        n.flans_malz = fmalz[0]
    tk = asme.malzeme_bul(d.get("takviye", ""))
    if tk:
        n.takviye = tk[0]
    det = re.search(r"UW-?16\.?1\s*\(?([A-Z]+(?:-\d)?)\)?|\(([A-Z])(?:-\d)?\)", sade(d.get("detay", "")))
    if det:
        n.baglanti_nozul = f"UW-16.1({(det.group(1) or det.group(2)).lower()})"
    if d.get("yer"):
        n.yer = d["yer"].strip()
    return n


# ---------------------------------------------------------------- satır bazlı nozul bilgileri (BOM / hesap)
def nozul_detaylari(belgeler: list[Belge], nozullar: list[Nozul]):
    """Malzeme listesi / hesap raporunda nozul işaretinin geçtiği satırlardan eksikleri tamamlar."""
    if not nozullar:
        return
    for n in nozullar:
        isaretler = [x.strip() for x in re.split(r"[,/&]", n.isaret) if x.strip()]
        for b in belgeler:
            for s in b.satirlar:
                t = sade(s.metin)
                if not any(re.search(r"(?<![A-Z0-9])" + re.escape(i) + r"(?![A-Z0-9])", t) for i in isaretler):
                    continue
                malzler = asme.malzeme_bul(t)
                if not malzler:
                    continue
                for x in malzler:
                    tur = asme.malzeme_turu(x)
                    if re.search(r"\bPAD\b|RE-?PAD|REINF|TAKVIYE", t) and tur == "levha":
                        n.takviye = n.takviye or x
                    elif tur == "flans" and re.search(r"FLANGE|FLG|FLANS|\bWN\b|LWN|BLIND", t):
                        n.flans_malz = n.flans_malz or x
                    elif tur in ("boru", "levha", "flans") and re.search(r"NECK|PIPE|BORU|BOYUN|NOZZLE|LWN", t):
                        if not (tur == "flans" and not re.search(r"LWN|FORG|NECK", t)):
                            n.nozul_malz = n.nozul_malz or x
                if not n.kalinlik:
                    m = re.search(r"SCH\.?\s*(XXS|XS|STD|\d{2,3}S?)", t)
                    nps = asme.nps_bul(n.boyut)
                    if m and nps:
                        k = asme.schedule_kalinlik(nps, m.group(1))
                        if k:
                            n.kalinlik = f"{k:.2f} mm"
    for n in nozullar:
        if not n.nozul_malz and n.flans_tipi == "LWN" and n.flans_malz:
            n.nozul_malz = n.flans_malz   # uzun boyunlu flanşta boyun flanşla tek parça


# ---------------------------------------------------------------- malzeme listesi (gövde / kafa)
PARCA = {
    "kabuk": r"\b(?:SHELL|GOVDE|CYLINDER|SILINDIR)\b(?!\s*(?:FLANGE|FLG))",
    "kafa": r"\b(?:HEAD|KAFA|DISHED|DOME|BOMBE|ELLIPSOIDAL|TORISPHERICAL)\b",
}


def malzeme_listesi(belgeler: list[Belge]):
    """(kabuk_malz, kabuk_kal, kafa listesi [(yer, malz, kal, satır)], kaynak) döndürür."""
    kabuk, kafalar = None, []
    for b in belgeler:
        for s in b.satirlar:
            t = sade(s.metin)
            malz = asme.malzeme_bul(t)
            if not malz:
                continue
            kal = None
            m = re.search(r"(?:\bT\s*=\s*|THK\.?\s*|THICKNESS\s*|KAL\.?\s*|\bt\s*=\s*)(" + S + r")", t) or \
                re.search(r"(" + S + r")\s*MM\s*(?:THK|THICK|NOM)", t) or \
                re.search(r"(?<![\d.])(" + S + r")\s*MM\b", t)
            if m:
                kal = m.group(1).replace(",", ".")
            if re.search(PARCA["kabuk"], t) and not kabuk:
                kabuk = (malz[0], kal, b.kaynak(s.sayfa))
            elif re.search(PARCA["kafa"], t) and not re.search(r"FLANGE|BOLT|CIVATA|NOZZLE", t):
                yer = "Top" if re.search(r"\bTOP\b|UPPER|UST", t) else \
                      "Bottom" if re.search(r"BOTTOM|LOWER|\bALT\b", t) else \
                      "Left" if re.search(r"LEFT|\bSOL\b", t) else "Right" if re.search(r"RIGHT|\bSAG\b", t) else ""
                mn = re.search(r"MIN(?:IMUM|\.)?\s*(?:THK\.?|THICKNESS|KAL\.?)?\s*[:=]?\s*(" + S + r")\s*MM", t)
                kafalar.append((yer, malz[0], kal, t, b.kaynak(s.sayfa), mn.group(1).replace(",", ".") if mn else None))
    return kabuk, kafalar


def kafa_geometrisi(metin: str) -> dict:
    t = sade(metin)
    g = {}
    if re.search(r"2\s*:\s*1|ELLIP|ELIPS|S\.?E\.?\s*HEAD|SEMI-?ELL", t):
        m = re.search(r"(\d(?:[.,]\d)?)\s*:\s*1", t)
        g["elips"] = f"{m.group(1).replace(',', '.')}:1" if m else "2:1"
    elif re.search(r"TORISPH|F\s*&\s*D|KLOPPER|KORBBOGEN|FLANGED\s*(?:AND|&)\s*DISHED|TORISFERIK", t):
        g["tori"] = True
    elif re.search(r"HEMI|YARIKURE", t):
        g["yarikure"] = True
    elif re.search(r"CONIC|KONIK|\bCONE\b", t):
        g["koni"] = True
    elif re.search(r"\bFLAT\b|DUZ\s*KAPAK|BLIND|COVER\s*PLATE", t):
        g["duz"] = True
    return g


# ---------------------------------------------------------------- çizim numaraları
CIZIM_NO = re.compile(r"\b([A-Z]{2,6}[-_ ]?\d{2,6}(?:[-_]\d{1,4}){1,5})(?:[-_ ]?(?:REV\.?|R)\s*[-_.]?\s*([0-9A-Z]{1,2}))?\b")


def cizim_numaralari(cizimler: list[Belge]) -> list[tuple[str, str]]:
    """Her çizim için (çizim no + revizyon, kaynak). Önce antet etiketleri, sonra dosya adı."""
    sonuc = []
    for b in cizimler:
        no, rev = None, None
        for s in b.satirlar:
            t = sade(s.metin)
            if not no:
                m = re.search(r"(?:DWG|DRAWING|DRAW\.|CIZIM|DOC(?:UMENT)?)\s*(?:NO|NUMBER|N0|NR)\.?\s*[:.]?\s*([A-Z0-9][A-Z0-9_./-]{4,})", t)
                if m:
                    no = m.group(1).strip(".-")
            if not rev:
                m = re.search(r"\bREV(?:ISION|IZYON)?\.?\s*(?:NO\.?)?\s*[:.]?\s*([0-9A-Z]{1,2})\b", t)
                if m and m.group(1) not in ("NO", "DATE", "BY"):
                    rev = m.group(1)
        dosya = os.path.splitext(b.ad)[0].upper()
        m = CIZIM_NO.search(dosya.replace(" ", "-"))
        if m and (not no or no.replace("-", "") in dosya.replace("-", "") or len(m.group(1)) > len(no or "")):
            no = m.group(1)
            rev = m.group(2) or rev
        if not no:
            no = os.path.splitext(b.ad)[0]
        if rev and not re.search(r"[-_ ]R(?:EV)?\.?\s*[-_.]?" + re.escape(rev) + r"$", no):
            no = f"{no}-R{rev}"
        sonuc.append((no, b.kaynak(0)))
    return sonuc


# ---------------------------------------------------------------- hesap raporundan notlar
def _standart(s: str) -> str:
    m = re.match(r"ASCE[- ]?7[- ]?(?:20)?(\d\d)$", s.strip())
    return f"ASCE 7-{m.group(1)}" if m else s.strip()


def _paragraf(s: str) -> str:
    """'UCS-66(A)' -> 'UCS-66(a)'"""
    return re.sub(r"\(([A-Z])\)", lambda m: f"({m.group(1).lower()})", re.sub(r"\s+", "", s))


def hesap_notlari(hesaplar: list[Belge]) -> tuple[list[str], dict]:
    """Remarks'a girecek tipik açıklamalar (WRC, ASCE, AISC...) ve bilgiler."""
    metin = sade("\n".join(b.tum_metin for b in hesaplar))
    notlar, bilgi = [], {}
    wrc = sorted(set(re.findall(r"WRC[- ]?(537|297|107|368)", metin)))
    if wrc:
        notlar.append(f"Nozzle external load calculations are made per WRC {', '.join(wrc)}.")
    if re.search(r"LIFTING\s*LUG|TAILING\s*LUG|KALDIRMA\s*KULAG", metin):
        notlar.append("Lifting and tailing lug calculations are included in the design calculation report.")
    m = re.search(r"WIND\s*(?:DESIGN\s*)?CODE\s*[:.]?\s*(ASCE[- ]?7[- ]?(?:\d{4}|\d\d)|EN\s*1991[-\d]*|UBC\s*\d+|IS\s*875)", metin)
    if m:
        ek = []
        for etk, d in (("Exp.", r"EXPOSURE\s*(?:CATEGORY|CONSTANT)?\s*[:.]?\s*([BCD])\b"),
                       ("Risk Category", r"RISK\s*CATEGORY\s*[:.]?\s*(I{1,3}V?|IV|[1-4])\b"),
                       ("Basic Wind Speed", r"BASIC\s*WIND\s*SPEED[^:\d]*[:.]?\s*(" + S + r"\s*(?:M/S|KM/H|MPH))")):
            x = re.search(d, metin)
            if x:
                ek.append(f"{etk}: {x.group(1).replace('M/S', 'm/s')}")
        notlar.append(f"Wind calculations are performed per {_standart(m.group(1))}" +
                      (f" ({' / '.join(ek)})." if ek else "."))
    m = re.search(r"(?:SEISMIC|EARTHQUAKE)\s*(?:DESIGN\s*)?CODE\s*[:.]?\s*(ASCE[- ]?7[- ]?(?:\d{4}|\d\d)|EN\s*1998[-\d]*|UBC\s*\d+|TBDY|TDBT)", metin)
    if m:
        notlar.append(f"Seismic calculations are performed per {_standart(m.group(1))}.")
    if re.search(r"\bAISC\b", metin) and re.search(r"\bLEG", metin):
        notlar.append("Leg calculations are performed per AISC.")
    if re.search(r"SADDLE", metin) and re.search(r"ZICK", metin):
        notlar.append("Saddle calculations are performed per L.P. Zick method.")
    # darbe testi muafiyeti (UCS-66 / UG-20(f))
    m = re.search(r"(UG-20\s*\(F\)|UCS-66\s*\(?[A-Z]?\)?|UCS-68\s*\(C\)|UHA-51|UCS-66\.1)", metin)
    if re.search(r"IMPACT\s*TEST(?:ING|S)?\s*(?:IS\s*)?(?:NOT\s*REQUIRED|EXEMPT)|EXEMPT\s*FROM\s*IMPACT|NO\s*IMPACT", metin):
        bilgi["darbe_testi"] = "No" + (f" - exempt per {_paragraf(m.group(1))}" if m else " - exempt per UCS-66")
    elif re.search(r"IMPACT\s*TEST(?:ING)?\s*(?:IS\s*)?REQUIRED", metin):
        bilgi["darbe_testi"] = "Yes - see impact test records"
    return notlar, bilgi


# ---------------------------------------------------------------- ana akış
def cikar(belgeler: list[Belge], proje: Proje | None = None, ilerleme=None) -> Proje:
    p = proje or Proje()
    cizimler = [b for b in belgeler if b.tur == "cizim" and not b.hata]
    hesaplar = [b for b in belgeler if b.tur == "hesap" and not b.hata]
    sira = cizimler + hesaplar   # çizim önce

    comp = [b for b in hesaplar if compress.compress_mi(b.yol)]
    adimlar = 9 + len(comp)
    adim = [0]

    def ilerle(ad):
        adim[0] += 1
        if ilerleme:
            ilerleme(adim[0], adimlar, ad)

    def koy(anahtar, desenler, birim, haric=None, ezme=False):
        for grup in (cizimler, hesaplar):
            v, k = _ilk(grup, desenler, birim, haric)
            if v:
                p.set(anahtar, v, k, ezme=ezme)

    # 1) basınç / sıcaklık
    ilerle("Basınç ve sıcaklıklar")
    TEST_HARIC = r"TEST|UG-?99|HYDRO|PNEU|\*\s*M\.?A\.?W\.?P"
    koy("mawp_ic", D_MAWP_IC, BAS, haric=TEST_HARIC)
    koy("tasarim_basinc", D_TASARIM_P, BAS, haric=TEST_HARIC)
    # dış MAWP: önce çizim (etiketli değer ya da tam vakum), sonra hesap
    for grup in (cizimler, hesaplar):
        if p.get("mawp_dis"):
            break
        v, k = _ilk(grup, D_MAWP_DIS, BAS, haric=TEST_HARIC)
        if v:
            p.set("mawp_dis", v, k, ezme=False)
            break
        for b in grup:
            for s in b.satirlar:
                t = sade(s.metin)
                if re.search(r"EXT(?:ERNAL|\.)?|DIS\s*(?:TASARIM\s*)?BASINC|VACUUM|VAKUM", t) and \
                        re.search(r"\bF\.?\s*V\.?\b|FULL\s*VAC|TAM\s*VAKUM", t):
                    p.set("mawp_dis", "FV", b.kaynak(s.sayfa), ezme=False)
    koy("sicaklik_ic", D_TASARIM_T, SIC)
    koy("sicaklik_dis", D_TASARIM_T_DIS, SIC)
    koy("mdmt", D_MDMT, SIC)
    for grup in (cizimler, hesaplar):   # "MDMT -18 °C at 0.628 MPa"
        for b in grup:
            for s in b.satirlar:
                t = sade(s.metin)
                m = re.search(r"(?:M\.?D\.?M\.?T|MIN(?:IMUM)?\s*DESIGN\s*METAL\s*TEMP\w*)[^@]*?" + r"(" + S + r")\s*°?\s*C\b\s*(?:@|AT)\s*(" + S + r")\s*(" + BAS + r")", t)
                if m:
                    p.set("mdmt_basinc", _birim_duzelt(f"{m.group(2)} {m.group(3)}"), b.kaynak(s.sayfa), ezme=False)
    # kapasite (U-3 formları, W-3 (6)): "VOLUME", "CAPACITY", "HACIM"
    koy("kapasite", [r"(?:(?:VESSEL|TOTAL|GROSS)\s*)?(?:VOLUME|CAPACITY)(?!\s*OF\s*(?:METAL|WELD))", r"HACIM"],
        r"(?:M3|M³|M\^3|L\b|LITERS?|LITRES?|FT3|FT³|CU\.?\s*FT|GAL(?:LONS?)?)", haric=r"FLOW|PER\s*HOUR|/H")
    if p.get("kapasite"):
        p.alanlar["kapasite"].deger = re.sub(r"(?i)\s*(M3|M\^3|M³)$", " m³", p.get("kapasite"))
    koy("lsr", D_LSR, r"(?:)", haric=r"ALLOWABLE")
    if p.get("lsr"):
        x = asme.sayi(p.get("lsr"))
        p.alanlar["lsr"].deger = f"{x:.3f}".rstrip("0").rstrip(".") if x and 0.3 < x < 3 else ""

    # 2) test
    ilerle("Basınç testi")
    v, k = None, None
    for grup in (cizimler, hesaplar):
        v, k = _ilk(grup, D_PNOMATIK, BAS)
        if v:
            p.set("test_basinc", v, k, ezme=False)
            p.set("test_tipi", "Pneumatic", k, ezme=False)
            break
    if not p.get("test_basinc"):
        koy("test_basinc", D_HIDRO, BAS, haric=r"PNEUMATIC|PNOMATIK|STRESS|ALLOWABLE|GERILME|FIELD")
        if p.get("test_basinc"):
            p.set("test_tipi", "Hydro", p.alanlar["test_basinc"].kaynak, ezme=False)
    for grup in (cizimler, hesaplar):
        for b in grup:
            for s in b.satirlar:
                t = sade(s.metin)
                if re.search(r"TEST", t) and re.search(r"POSITION|KONUM", t):
                    if re.search(r"HORIZONTAL|YATAY", t):
                        p.set("test_konumu", "Horizontal", b.kaynak(s.sayfa), ezme=False)
                    elif re.search(r"VERTICAL|DIKEY", t):
                        p.set("test_konumu", "Vertical", b.kaynak(s.sayfa), ezme=False)

    # 3) genel / geometri
    ilerle("Genel bilgiler ve geometri")
    koy("kabuk_ca", D_CA, UZ)
    koy("kabuk_cap", D_ID, UZ)
    if p.get("kabuk_cap") and not re.search(r"\b(ID|OD)\b", p.get("kabuk_cap")):
        p.alanlar["kabuk_cap"].deger += " ID"
    if not p.get("kabuk_cap"):
        koy("kabuk_cap", D_OD, UZ)
        if p.get("kabuk_cap"):
            p.alanlar["kabuk_cap"].deger += " OD"
    koy("kabuk_boy", D_TT, UZ)
    for b in sira:
        for s in b.satirlar:
            t = sade(s.metin)
            m = re.search(D_EDITION, t) or (re.search(D_EDITION2, t) if "ASME" in t else None)
            if m:
                p.set("kod_baski", m.group(1), b.kaynak(s.sayfa), ezme=False)
                break
        if p.get("kod_baski"):
            break
    cc = []
    for b in sira:
        for s in b.satirlar:
            t = sade(s.metin)
            # "Use Code Case 2901-1  No" gibi ayar satırları kullanılan Code Case değildir
            if re.search(r"\bUSE\b|\bNO\s*$|\bNOT\s*(?:USED|APPLIED)|\bN/A\b", t):
                continue
            for m in re.finditer(r"CODE\s*CASE\s*(?:NO\.?\s*)?(\d{4}(?:-\d+)?)", t):
                if m.group(1) not in cc:
                    cc.append(m.group(1))
    if cc:
        p.set("code_case", ", ".join(cc), "çizim/hesap", ezme=False)
    for grup in (cizimler, hesaplar):
        for b in grup:
            t = sade(b.tum_metin)
            if not p.get("konum"):
                # "VERTICAL PUMP", "VERTICAL FORCE" gibi ifadeler kabın konumu değildir
                tk = re.sub(r"VERTICAL\s*(?:PUMP|FORCE|LOAD|SHEAR|REACTION|DISTANCE|DIRECTION)|"
                            r"HORIZONTAL\s*(?:SHOP\s*)?(?:HYDRO\w*\s*)?TEST|FOR\s*VERTICAL", " ", t)
                if re.search(r"\bSADDLES?\b|\bSEMER\b", tk) or re.search(r"HORIZONTAL\s*(?:VESSEL|DRUM|TANK)|YATAY\s*TANK", tk):
                    p.set("konum", "Horizontal", b.kaynak(0), ezme=False)
                elif re.search(r"\bSKIRT\b|\bETEK\b|VERTICAL\s*(?:VESSEL|DRUM|TANK)|DIKEY\s*TANK", tk):
                    p.set("konum", "Vertical", b.kaynak(0), ezme=False)
                elif re.search(r"\bVERTICAL\b|\bDIKEY\b|\bVERT\.", tk):
                    p.set("konum", "Vertical", b.kaynak(0), ezme=False)
                elif re.search(r"\bHORIZONTAL\b|\bYATAY\b", tk):
                    p.set("konum", "Horizontal", b.kaynak(0), ezme=False)
            if not p.get("tanim"):
                m = re.search(r"\b(SEPARATOR|SCRUBBER|KNOCK[- ]OUT DRUM|DRUM|RECEIVER|ACCUMULATOR|FILTER|COLUMN|REACTOR|"
                              r"HEAT EXCHANGER|AIR RECEIVER|STORAGE TANK|PRESSURE VESSEL|TANK|AYIRICI|HAVA TANKI|DEPO|TANK)\b", t)
                if m:
                    tr = {"AYIRICI": "Separator", "HAVA TANKI": "Air Receiver", "DEPO": "Tank"}
                    p.set("tanim", tr.get(m.group(1), m.group(1).title()), b.kaynak(0), ezme=False)
            for s in b.satirlar:
                ts = sade(s.metin)
                # "LETHAL SERVICE: NO", "Design for lethal service ... No" lethal değildir
                if re.search(r"\bLETHAL\b|OLDURUCU", ts) and \
                        not re.search(r"\bNO\b|\bNOT\b|\bN/?A\b|\bYOK\b|DEGIL|\bNONE\b|\bHAYIR\b", ts):
                    p.set("ozel_servis", "Lethal service UW-2(a)", b.kaynak(s.sayfa), ezme=False)
                    break
            for etk, an in ((r"\b(?:CLIENT|CUSTOMER|PURCHASER|OWNER|MUSTERI|ALICI)\b", "musteri"),
                            (r"\b(?:PLANT\s*LOCATION|SITE|LOCATION\s*OF\s*INSTALLATION|INSTALLATION\s*SITE|KURULUM\s*YERI|SAHA)\b", "kurulum_yeri"),
                            (r"\b(?:SERIAL\s*NO|SERI\s*NO|JOB\s*NO|IS\s*NO|MFG\.?\s*S/?N|SERIAL\s*NUMBER)\b", "seri_no"),
                            (r"\b(?:NAT(?:IONAL|\.)?\s*BOARD\s*NO|NB\s*NO)\b", "nb_no"),
                            (r"(?:\bCRN\b)", "crn")):
                if not p.get(an):
                    v, k = _ilk([b], [etk + r"\.?\s*[:.]?"], None)
                    # değer harfle/rakamla başlamalı, ölçü gibi görünmemeli
                    if v and (not re.match(r"^[A-Z0-9]", v.upper().translate(pdfmetin._TR)) or
                              re.search(r"\d\s*(?:MM|MPA|BAR|°)", v.upper()) or
                              (an in ("musteri", "kurulum_yeri") and len(re.findall(r"[A-Za-zÇĞİÖŞÜçğıöşü]", v)) < 4) or
                              # başlık kutusunun komşu etiketleri değer değildir
                              re.search(r"\b(?:DOC\.?\s*NO|SHEET|REV\.?|SCALE|PROJECT|TITLE|DRAWN|CHECKED|APPROVED|"
                                        r"DATE|JOB)\b", v.upper())):
                        v = None
                    if v and len(v) > 1 and not re.match(r"^(?:NO|NUMBER|DATE|REV)\b", v):
                        p.set(an, v.title() if an in ("musteri", "kurulum_yeri") and v.isupper() else v, k, ezme=False)

    # 4) çizim numaraları
    ilerle("Çizim numaraları")
    cn = cizim_numaralari(cizimler)
    if cn:
        p.set("cizim_no", ", ".join(c for c, _ in cn), cn[0][1], ezme=False)
        if not p.get("seri_no"):
            for c, k in cn:
                m = re.search(r"(\d{3,5}-\d{2}-\d{2})", c)
                if m:
                    p.set("seri_no", m.group(1), k + " (çizim no'dan)", ezme=False)
                    break

    # 5) malzeme listesi
    ilerle("Malzeme listesi (gövde ve kafalar)")
    kabuk, kafalar = malzeme_listesi(cizimler)
    k2, kf2 = malzeme_listesi(hesaplar)
    kabuk = kabuk or k2
    kafalar = kafalar or kf2
    if kabuk:
        p.set("kabuk_malzeme", kabuk[0], kabuk[2], ezme=False)
        if kabuk[1]:
            p.set("kabuk_kalinlik", f"{kabuk[1]} mm", kabuk[2], ezme=False)
    yerler_dikey, yerler_yatay = ["Top", "Bottom"], ["Left", "Right"]
    for i, ab in enumerate(("a", "b")):
        if i >= len(kafalar):
            if kafalar:   # tek kafa satırı (ör. "2 HEADS") -> iki kafa aynı
                kafalar.append(kafalar[0])
            else:
                break
        yer, malz, kal, satir, kay, kmin = kafalar[i]
        p.set(f"kafa_{ab}_malzeme", malz, kay, ezme=False)
        if kmin:
            p.set(f"kafa_{ab}_min", f"{kmin} mm", kay, ezme=False)
        elif kal:
            p.set(f"kafa_{ab}_min", f"{kal} mm", kay + " (nominal; şekillendirme sonrası min. kontrol edin)", ezme=False)
        varsay = (yerler_dikey if p.get("konum") != "Horizontal" else yerler_yatay)[i]
        p.set(f"kafa_{ab}_yer", yer or varsay, kay, ezme=False)
        g = kafa_geometrisi(satir)
        if "elips" in g:
            p.set(f"kafa_{ab}_elips", g["elips"], kay, ezme=False)
        if "koni" in g:
            m = re.search(r"(\d{1,2}(?:[.,]\d)?)\s*°", satir)
            if m:
                p.set(f"kafa_{ab}_koni", f"{m.group(1)}°", kay, ezme=False)
        if g.get("tori"):
            m = re.search(r"(?:CROWN|L\s*=|R\s*=)\s*(" + S + r")", satir)
            if m:
                p.set(f"kafa_{ab}_crown", f"{m.group(1)} mm", kay, ezme=False)
            m = re.search(r"(?:KNUCKLE|r\s*=|IKR)\s*(" + S + r")", satir)
            if m:
                p.set(f"kafa_{ab}_knuckle", f"{m.group(1)} mm", kay, ezme=False)
        if g.get("duz"):
            p.set(f"kafa_{ab}_duz", p.get("kabuk_cap"), kay, ezme=False)
        if g.get("yarikure") and asme.uzunluk_mm(p.get("kabuk_cap")):
            p.set(f"kafa_{ab}_yarikure", f"{asme.uzunluk_mm(p.get('kabuk_cap')) / 2:g} mm", kay, ezme=False)
    # şekillendirme sonrası min. kalınlık etiketi
    v, k = _ilk(sira, [r"MIN(?:IMUM|\.)?\s*(?:THK|THICKNESS|KALINLIK)\.?\s*(?:AFTER\s*FORMING|SEKILLENDIRME\s*SONRASI)",
                       r"(?:THK|THICKNESS)\s*AFTER\s*FORMING"], UZ)
    if v:
        for ab in ("a", "b"):
            p.set(f"kafa_{ab}_min", v, k)

    # 6) dikişler ve radyografi
    ilerle("Kaynak dikişleri, radyografi, ısıl işlem")
    _dikisler(p, cizimler, hesaplar)

    # 7) nozullar
    ilerle("Nozul listesi")
    nozullar = nozul_tablosu(cizimler) or nozul_tablosu(hesaplar)
    nozul_detaylari(cizimler + hesaplar, nozullar)
    if nozullar and not p.nozullar:
        p.nozullar = nozullar
    det = None
    for b in sira:
        m = re.search(r"UW-?16\.1\s*\(?\s*([A-Z](?:-\d)?)\s*\)?", sade(b.tum_metin))
        if m:
            det = f"UW-16.1({m.group(1).lower()})"
            break
    for n in p.nozullar:
        if not n.ca and p.get("kabuk_ca"):
            n.ca = p.get("kabuk_ca")
        if det and not n.baglanti_nozul:
            n.baglanti_nozul = det

    # 8) destekler
    ilerle("Destekler")
    t = sade(" ".join(b.tum_metin for b in cizimler) or " ".join(b.tum_metin for b in hesaplar))
    if re.search(r"\bSKIRT\b|\bETEK\b", t):
        p.set("etek", "Yes", "çizim", ezme=False)
    else:
        p.set("etek", "No", "kural (çizimde etek yok)", ezme=False)
    m = re.search(r"(\d)\s*(?:X\s*)?(?:SUPPORT\s*)?LEGS?\b|LEGS?\s*[:=]?\s*(\d)\s*(?:PCS|NOS|ADET)|(\d)\s*(?:ADET\s*)?AYAK", t)
    if m:
        p.set("ayak_sayisi", next(x for x in m.groups() if x), "çizim", ezme=False)
    m = re.search(r"(\d)\s*(?:X\s*)?(?:SUPPORT\s*)?LUGS?\b|(\d)\s*(?:ADET\s*)?(?:DESTEK\s*)?KULAK", t)
    if m and not re.search(r"LIFTING\s*LUGS?", t[max(0, m.start() - 15):m.end()]):
        p.set("kulak_sayisi", next(x for x in m.groups() if x), "çizim", ezme=False)
    m = re.search(r"\b([2-9])\s*(?:X\s*|PCS\.?\s*|NOS\.?\s*|ADET\s*)SADDLES?\b|NUMBER\s*OF\s*SADDLES\s*[:=]?\s*(\d)|"
                  r"\b([2-9])\s*ADET\s*SEMER", t)
    if m:
        p.set("diger_destek", f"Saddles ({next(x for x in m.groups() if x)})", "çizim", ezme=False)
    if p.get("ayak_sayisi") or p.get("kulak_sayisi") or p.get("diger_destek"):
        yer = "shell" if p.get("konum") == "Horizontal" or re.search(r"LEG.{0,40}SHELL|SHELL.{0,40}LEG", t) else "shell"
        p.set("destek_baglanti", f"Welded to {yer}", "kural", ezme=False)

    # 9) hesap notları
    ilerle("Hesap raporundan notlar")
    notlar, bilgi = hesap_notlari(hesaplar)
    p.bilgiler["hesap_notlari"] = notlar
    if bilgi.get("darbe_testi"):
        p.set("darbe_testi", bilgi["darbe_testi"], "hesap", ezme=False)
    # basınç tutan kapaklar (W-3 (53))
    kap = []
    for b in cizimler:
        for s in b.satirlar:
            t = sade(s.metin)
            if re.search(r"BLIND\s*FLANGE|\bBLIND\b|COVER|KOR\s*FLANS|KAPAK", t) and asme.malzeme_bul(t):
                kap.append("Pressure-retaining cover: " + _kapak_metni(s))
            elif re.search(r"\bSTUD|\bBOLT|CIVATA|\bNUT\b|SOMUN", t) and asme.malzeme_bul(t) and \
                    any(asme.malzeme_turu(x) == "civata" for x in asme.malzeme_bul(t)) and \
                    not re.search(r"SADDLE|SEMER|\bSHELL\b|\bHEAD\b|U-?BOLT|ANCHOR|LUG\b|PLUG|\bPIPE\b|"
                                  r"SUPPORT|CLIP|INTERNAL|LADDER|PLATFORM", t):   # kapak cıvatası olmayanlar
                kap.append(("Cover bolting: " if re.search(r"BOLT|STUD|CIVATA", t) else "Cover nuts: ") + _kapak_metni(s))
    if kap and not p.kapaklar:
        p.kapaklar = kap[:8]

    # 10) COMPRESS hesap raporu: özet tablolarından okunan değerler önceliklidir
    mesajlar = []
    for b in comp:
        ilerle(f"COMPRESS hesap raporu: {b.ad}")
        try:
            mesajlar += compress.uygula(
                p, b.yol, lambda s, n, ad=b.ad: ilerleme and ilerleme(adim[0], adimlar,
                                                                      f"COMPRESS hesap raporu {ad}: sayfa {s}/{n}"))
        except Exception as e:  # noqa: BLE001 - bir dosyanın hatası tüm çıkarımı durdurmasın
            mesajlar.append(f"{b.ad}: COMPRESS özetleri okunamadı ({type(e).__name__}: {e})")
    if comp:
        for n in p.nozullar:
            if det and not n.baglanti_nozul:
                n.baglanti_nozul = det
    p.bilgiler["okuma_mesajlari"] = p.bilgiler.get("okuma_mesajlari", []) + mesajlar
    return p


def _kapak_metni(s: Satir) -> str:
    """Malzeme listesi satırından sıra no'yu at, tekrar eden ölçüyü çıkar, malzemeyi ASME biçiminde yaz."""
    parca = [h.metin.strip() for h in s.hucreler]
    if parca and re.fullmatch(r"\d{1,3}\.?", parca[0]):
        parca = parca[1:]
    sonuc = []
    for x in parca:
        m = asme.malzeme_bul(x)
        if m and len(x) < 25:
            x = m[0]
        if x and not any(x in y for y in sonuc):
            sonuc.append(x)
    return " - ".join(sonuc)


def _dikisler(p: Proje, cizimler, hesaplar):
    sira = cizimler + hesaplar
    for b in sira:
        for s in b.satirlar:
            t = sade(s.metin)
            if re.search(r"RADIOGRAPH|\bRT\b|RADYOGRAF", t):
                rt = asme.rt_normal(t)
                if rt:
                    if re.search(r"LONG|BOYUNA|CAT(?:EGORY)?\.?\s*A\b", t):
                        p.set("boy_rt", rt.title(), b.kaynak(s.sayfa), ezme=False)
                    elif re.search(r"CIRC|GIRTH|CEVRESEL|CAT(?:EGORY)?\.?\s*B\b", t):
                        p.set("cevre_rt", rt.title(), b.kaynak(s.sayfa), ezme=False)
                    else:
                        p.set("boy_rt", rt.title(), b.kaynak(s.sayfa), ezme=False)
                        p.set("cevre_rt", rt.title(), b.kaynak(s.sayfa), ezme=False)
                m = re.search(r"\bRT[- ]?([1-4])\b", t)
                if m:
                    p.bilgiler["rt_isareti"] = f"RT {m.group(1)}"
            if re.search(r"JOINT\s*EFF|WELD\s*EFF|KAYNAK\s*VERIM|BIRLESIM\s*VERIM|\bE\s*[:=]", t):
                for m in re.finditer(r"(LONG\w*|CIRC\w*|BOYUNA|CEVRESEL)?[^0-9]{0,25}?(1(?:[.,]0+)?|0[.,]\d{1,2}|100|85|70|65|60)\s*(%)?", t):
                    v = m.group(2).replace(",", ".")
                    e = float(v) / (100 if float(v) > 1.0001 else 1)
                    if not 0.4 <= e <= 1.0:
                        continue
                    yuzde = f"{e * 100:g}"
                    if m.group(1) and m.group(1).startswith(("CIRC", "CEVRE")):
                        p.set("cevre_e", yuzde, b.kaynak(s.sayfa), ezme=False)
                    elif m.group(1):
                        p.set("boy_e", yuzde, b.kaynak(s.sayfa), ezme=False)
                    else:
                        p.set("boy_e", yuzde, b.kaynak(s.sayfa), ezme=False)
                        p.set("cevre_e", yuzde, b.kaynak(s.sayfa), ezme=False)
            if re.search(r"\bPWHT\b|POST\s*WELD\s*HEAT|ISIL\s*ISLEM|GERILIM\s*GIDERME|STRESS\s*RELIEV", t):
                if re.search(r"\bNO\b|NOT\s*REQ|N/?A\b|YOK|GEREKMEZ|NONE", t):
                    p.set("isil_islem_sicaklik", "N/A", b.kaynak(s.sayfa), ezme=False)
                    p.set("isil_islem_sure", "N/A", b.kaynak(s.sayfa), ezme=False)
                else:
                    m = re.search(r"(\d{3})\s*°?\s*C\b", t)
                    if m:
                        p.set("isil_islem_sicaklik", f"{m.group(1)} °C", b.kaynak(s.sayfa), ezme=False)
                    m = re.search(r"(" + S + r")\s*(?:HR|HOUR|SAAT|H\b)", t)
                    if m:
                        p.set("isil_islem_sure", m.group(1), b.kaynak(s.sayfa), ezme=False)
                    m = re.search(r"(" + S + r")\s*(?:MIN|DK|DAKIKA)", t)
                    if m and not p.get("isil_islem_sure"):
                        p.set("isil_islem_sure", f"{float(m.group(1).replace(',', '.')) / 60:g}", b.kaynak(s.sayfa), ezme=False)
            if re.search(r"(?:HEAD|KAFA).{0,40}(?:NORMALI[SZ]|HOT\s*FORM|SICAK\s*SEKIL|HEAT\s*TREAT)", t):
                m = re.search(r"(\d{3})\s*°?\s*C.{0,12}?(\d{1,3})\s*(MIN|DK|HR|H\b|SAAT)", t)
                if m:
                    sure = m.group(2) + (" min" if m.group(3) in ("MIN", "DK") else " hr")
                    for ab in ("a", "b"):
                        p.set(f"kafa_{ab}_isil", f"{m.group(1)} °C / {sure}", b.kaynak(s.sayfa), ezme=False)
                elif re.search(r"NORMALI[SZ]", t):
                    m = re.search(r"(\d{3})\s*°?\s*C\b", t)
                    for ab in ("a", "b"):
                        eski = p.get(f"kafa_{ab}_isil")
                        if not eski or (m and eski == "Normalized"):   # sıcaklıklı not, sıcaklıksızı geçer
                            p.set(f"kafa_{ab}_isil", "Normalized" + (f" @ {m.group(1)} °C" if m else ""),
                                  b.kaynak(s.sayfa))
            m = re.search(r"(\d+)\s*(?:COURSES|SHELL\s*COURSES|KURS|SHELL\s*PLATES|GOVDE\s*SACI)", t)
            if m and int(m.group(1)) < 30:
                p.set("kurs_sayisi", m.group(1), b.kaynak(s.sayfa), ezme=False)
