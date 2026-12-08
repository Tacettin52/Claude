"""Çizimdeki malzeme listesi (BOM) ve poz balonlarını okur.

BOM tablosu başlık satırından bulunur ("Pos." / "Poz" + "Qty." / "Adet" ...). Sütun sınırları
başlık yazılarının x konumlarından çıkarılır. Satın alınan / bağlantı elemanı pozlar kaynak dışı sayılır.
"""
import math
import re

import pymupdf

BASLIKLAR = {
    "poz": [r"^pos\.?$", r"^poz\.?$", r"^item$", r"^no\.?$"],
    "adet": [r"^qty\.?$", r"^adet$", r"^quantity$", r"^miktar$"],
    "urun_no": [r"^product\s?no\.?$", r"^part\s?no\.?$", r"^parça\s?no$", r"^ürün\s?no$", r"^drawing\s?no\.?$"],
    "tanim": [r"^description$", r"^tanım$", r"^açıklama$", r"^designation$", r"^parça\s?adı$"],
    "olcu": [r"^size$", r"^ölçü$", r"^boyut$", r"^dimension$"],
    "standart": [r"^standard$", r"^standart$"],
    "malzeme": [r"^material$", r"^malzeme$"],
    "agirlik": [r"^weight$", r"^ağırlık$"],
    "cizim_var": [r"^draw\s?exist$", r"^drawing$", r"^çizim\s?var$"],
    "kat": [r"^cat\*?$", r"^kategori$"],
    # okunup yok sayılan sütunlar (değerleri komşu sütuna karışmasın diye)
    "_yuzey": [r"^surface\s?treatment$", r"^yüzey"],
    "_tedarikci": [r"^supplier$", r"^tedarikçi$"],
    "_tedarikci_no": [r"^art\.?\s?nr\.?", r"^art\.?\s?no"],
    "_saglayan": [r"^[A-Z]{2,4}\*{1,2}$"],
}
BAGLANTI_RE = re.compile(
    r"\b(bolt|nut|washer|screw|stud|rivet|pin|eyebolt|sign|plate\s?name|nameplate|label|gasket|seal|"
    r"civata|cıvata|somun|pul|vida|perçin|conta|etiket|levha\s?isim|rulman|motor|gear|cylinder|"
    r"grease|nipple|valve|nozzle\s?insert)\b", re.I)
STANDART_URUN_RE = re.compile(r"^(ISO|DIN|EN|ASME|ANSI|TS)\s?\d", re.I)


def _satirlar(page):
    sat = []
    for b in page.get_text("dict")["blocks"]:
        for ln in b.get("lines", []):
            t = "".join(s["text"] for s in ln["spans"]).strip()
            if t:
                x0, y0, x1, y1 = ln["bbox"]
                sat.append((x0, y0, x1, y1, t))
    return sat


def bom_oku(page):
    """Sayfadaki BOM tablosunu {poz: {...}} olarak döndürür."""
    sat = _satirlar(page)
    # başlık satırı: "Pos." ve "Qty." aynı yükseklikte
    adaylar = []
    for s in sat:
        if any(re.match(p, s[4], re.I) for p in BASLIKLAR["poz"]):
            ayni = [t for t in sat if abs(t[1] - s[1]) < 3 and t[0] > s[0] - 1]
            if any(any(re.match(p, t[4], re.I) for p in BASLIKLAR["adet"]) for t in ayni):
                adaylar.append((s, ayni))
    tablolar = {}
    for s, ayni in adaylar:
        sutun = []  # (x0, anahtar)
        for t in ayni:
            for k, pats in BASLIKLAR.items():
                if any(re.match(p, t[4], re.I) for p in pats) and k not in [a for _, a in sutun]:
                    sutun.append((t[0], k))
                    break
        sutun.sort()
        if len(sutun) < 3:
            continue
        sag = max(t[2] for t in ayni) + 60
        sol = s[0] - 3
        hy = s[1]
        satir_h = s[3] - s[1]
        # satırlar: başlığın altında veya üstünde; poz sütununda sayı olanlar
        pozlar = [t for t in sat if sol - 2 <= t[0] <= sol + 20 and re.fullmatch(r"\d{1,3}[a-zA-Z]?", t[4])
                  and abs(t[1] - hy) > satir_h * 0.5 and abs(t[1] - hy) < satir_h * 80]
        if not pozlar:
            continue
        # başlığa yakın tarafı seç ve kesintisiz satırları al
        alt = sorted([p for p in pozlar if p[1] > hy], key=lambda p: p[1])
        ust = sorted([p for p in pozlar if p[1] < hy], key=lambda p: -p[1])
        for grup in (alt, ust):
            onceki = hy
            for p in grup:
                if abs(p[1] - onceki) > satir_h * 3.5:
                    break
                onceki = p[1]
                kayit = {}
                for t in sat:
                    if abs(t[1] - p[1]) > satir_h * 0.45 or t[0] < sol - 2 or t[0] > sag:
                        continue
                    # hangi sütun
                    k = None
                    for x, ad in sutun:
                        if t[0] >= x - 4:
                            k = ad
                    if k:
                        kayit[k] = (kayit.get(k, "") + " " + t[4]).strip()
                if kayit.get("poz"):
                    tablolar[kayit["poz"]] = kayit
    for poz, k in tablolar.items():
        try:
            k["adet_n"] = int(float(re.sub(r"[^\d.,]", "", k.get("adet", "1")).replace(",", ".") or 1))
        except ValueError:
            k["adet_n"] = 1
        k["kaynakli"] = kaynakli_mi(k)
    return dict(sorted(tablolar.items(), key=lambda x: (len(x[0]), x[0])))


def kaynakli_mi(k):
    kat = (k.get("kat") or "").upper()
    if "PP" in kat:
        return False
    if STANDART_URUN_RE.match(k.get("urun_no", "")) and re.search(r"\bM\d|\b\d{1,2}\s?$", k.get("urun_no", "")):
        return False  # ISO 4014 - M8 x 50 gibi standart bağlantı elemanı
    if BAGLANTI_RE.search(k.get("tanim", "")):
        return False
    if METAL_DISI_RE.search(k.get("tanim", "") + " " + k.get("malzeme", "")):
        return False  # conta, seramik, kauçuk vb. kaynaklanmaz
    return True


METAL_DISI_RE = re.compile(r"(?i)seal|gasket|conta|keram|ceram|rubber|kauçuk|epdm|ptfe|teflon|felt|"
                           r"insulat|izolas|plastic|plasti̇k|nylon|polyam|\bpe\b|\bpp\b|\bpvc\b|viton|silikon|silicon")


def balonlar(sv, pozlar):
    """Poz balonlarını (daire içindeki numara) ve oklarının gösterdiği noktaları bulur.
    Dönen: [{poz, x, y (balon merkezi), uc: (x,y) veya None}]"""
    olcek = max(sv.rect.width, sv.rect.height)
    mat = sv.page.rotation_matrix
    daireler = []
    for path in sv.page_cizimler:
        its = path["items"]
        if len(its) == 4 and all(i[0] == "c" for i in its):
            r = pymupdf.Rect(path["rect"]) * mat
            if 8 < r.width < olcek / 40 and abs(r.width - r.height) < 1.5:
                daireler.append(r)
    sonuc = []
    iz = None
    for x0, y0, x1, y1, t in sv.kelimeler:
        if t not in pozlar:
            continue
        if iz is None:
            from makine import Izgara
            iz = Izgara(sv.segmentler, 40)
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        for r in daireler:
            if abs((r.x0 + r.x1) / 2 - cx) < r.width * 0.25 and abs((r.y0 + r.y1) / 2 - cy) < r.height * 0.3:
                merkez = ((r.x0 + r.x1) / 2, (r.y0 + r.y1) / 2)
                yr = r.width / 2
                uc = None
                en = 0
                for j in iz.yakin(merkez[0], merkez[1], yr + 2):  # yalnızca balonun çevresindeki çizgiler
                    p1, p2, w = sv.segmentler[j]
                    for a, b in ((p1, p2), (p2, p1)):
                        if abs(math.dist(a, merkez) - yr) < 1.5 and math.dist(b, merkez) > yr * 1.5:
                            d = math.dist(b, merkez)
                            if d > en:
                                uc, en = (b.x, b.y), d
                sonuc.append(dict(poz=t, x=merkez[0], y=merkez[1], uc=uc))
                break
    return sonuc


def cizim_no(page, dosya_adi=""):
    """Antet bölgesindeki çizim numarasını bulur (dosya adındaki numara tercih edilir)."""
    W, H = page.rect.width, page.rect.height
    alan = pymupdf.Rect(W * 0.6, H * 0.75, W, H)
    sayilar = [w[4] for w in page.get_text("words", clip=alan) if re.fullmatch(r"\d{6,10}", w[4])]
    dosya_no = re.findall(r"\d{6,10}", dosya_adi or "")
    for d in dosya_no:
        if d in sayilar:
            return d
    # "Drawing no" etiketine en yakın sayı
    etiket = [w for w in page.get_text("words", clip=alan) if re.match(r"(?i)^(drawing|çizim|dwg)", w[4])]
    if etiket and sayilar:
        e = etiket[-1]
        aday = [w for w in page.get_text("words", clip=alan) if re.fullmatch(r"\d{6,10}", w[4])]
        aday.sort(key=lambda w: math.hypot(w[0] - e[0], w[1] - e[1]))
        return aday[0][4]
    if dosya_no:
        return dosya_no[0]
    return sayilar[-1] if sayilar else ""


def baslik(page):
    """Antetteki parça adı (Description) – yaklaşık."""
    W, H = page.rect.width, page.rect.height
    alan = pymupdf.Rect(W * 0.6, H * 0.8, W, H)
    en = ("", 0)
    for b in page.get_text("dict", clip=alan)["blocks"]:
        for ln in b.get("lines", []):
            for s in ln["spans"]:
                if s["size"] > en[1] and len(s["text"].strip()) > 4 and not re.fullmatch(r"[\d\s./-]+", s["text"]):
                    en = (s["text"].strip(), s["size"])
    return en[0]
