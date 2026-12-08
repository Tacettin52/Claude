"""Excel kaynak listesi ve numaralı kaynak haritası (PDF) üretimi."""
import io
import re
import math
from collections import Counter, defaultdict
from datetime import date

import pymupdf
from openpyxl import Workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter

from sablonlar import sablon
from tespit import cap_inc
from yerlesim import kilavuz, kutu_olcu, ok_ucu, renk, yazi_boyu

INCE = Side(style="thin", color="808080")
KENAR = Border(left=INCE, right=INCE, top=INCE, bottom=INCE)
BASLIK_DOLGU = PatternFill("solid", fgColor="1F4E78")
SAHA_DOLGU = PatternFill("solid", fgColor="FFF2CC")


def _sira_anahtari(k):
    m = re.match(r"^([A-Za-z]*)(\d+)", str(k.get("no", "")))
    on, n = (m.group(1), int(m.group(2))) if m else (str(k.get("no", "")), 0)
    return (k.get("sayfa", 0), on != "FW", on, n)


def excel_olustur(kaynaklar, tur, bilgi, sayfa_bilgi=None):
    sb = sablon(tur)
    kaynaklar = sorted(kaynaklar, key=_sira_anahtari)
    if sb.get("siniflar"):
        sutunlar = [("cizim", "Çizim No"), ("no", "Kaynak No"), ("sinif", "Sınıf")] + sb["sutunlar"]
    else:
        sutunlar = [("no", "Kaynak No"), ("sayfa", "Sayfa"), ("yer", "Atölye/Saha")] + sb["sutunlar"]
    sayfa_bilgi = sayfa_bilgi or []
    wb = Workbook()
    ws = wb.active
    ws.title = "Kaynak Listesi"

    son_harf = get_column_letter(len(sutunlar))
    ws.merge_cells(f"A1:{son_harf}1")
    ws["A1"] = f"KAYNAK LİSTESİ — {sb['ad'].replace('i', 'İ').replace('ı', 'I').upper()}"
    ws["A1"].font = Font(size=14, bold=True)
    ws["A1"].alignment = Alignment(horizontal="center")
    ust = [("Proje", bilgi.get("proje", "")), ("Çizim No", bilgi.get("cizim_no", "")),
           ("Rev", bilgi.get("rev", "")), ("Hat / Parça", bilgi.get("hat_no", "")),
           ("Hazırlayan", bilgi.get("hazirlayan", "")), ("Tarih", bilgi.get("tarih") or date.today().strftime("%d.%m.%Y"))]
    for i, (k, v) in enumerate(ust):
        r = 2 + i // 3
        c = 1 + (i % 3) * 3
        ws.cell(r, c, k).font = Font(bold=True)
        ws.cell(r, c + 1, v)

    bas = 5
    for j, (_, ad) in enumerate(sutunlar, 1):
        h = ws.cell(bas, j, ad)
        h.font = Font(bold=True, color="FFFFFF")
        h.fill = BASLIK_DOLGU
        h.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
        h.border = KENAR
    ws.row_dimensions[bas].height = 32

    for i, k in enumerate(kaynaklar, bas + 1):
        al = k.get("alanlar", {})
        for j, (anahtar, _) in enumerate(sutunlar, 1):
            if anahtar == "no":
                v = k.get("no", "")
            elif anahtar == "sayfa":
                v = k.get("sayfa", 0) + 1
            elif anahtar == "yer":
                v = "Saha" if k.get("saha") else "Atölye"
            elif anahtar == "cizim":
                sbi = sayfa_bilgi[k.get("sayfa", 0)] if k.get("sayfa", 0) < len(sayfa_bilgi) else {}
                v = sbi.get("cizim_no") or f"Sayfa {k.get('sayfa', 0) + 1}"
            elif anahtar == "sinif":
                v = (sb.get("siniflar") or {}).get(k.get("sinif"), k.get("sinif") or "")
            else:
                v = al.get(anahtar, "")
            c = ws.cell(i, j, v)
            c.border = KENAR
            c.alignment = Alignment(horizontal="center" if j <= 3 else "left", vertical="center")
            if k.get("saha"):
                c.fill = SAHA_DOLGU

    for j, (anahtar, ad) in enumerate(sutunlar, 1):
        uz = max([len(str(ad)) * 0.8] + [len(str(ws.cell(r, j).value or "")) for r in range(bas + 1, bas + 1 + len(kaynaklar))])
        ws.column_dimensions[get_column_letter(j)].width = max(8, min(40, uz + 2))
    ws.freeze_panes = ws.cell(bas + 1, 2)
    if kaynaklar:
        ws.auto_filter.ref = f"A{bas}:{son_harf}{bas + len(kaynaklar)}"
    ws.page_setup.orientation = "landscape"
    ws.page_setup.paperSize = ws.PAPERSIZE_A4
    ws.page_setup.fitToWidth = 1
    ws.page_setup.fitToHeight = 0
    ws.sheet_properties.pageSetUpPr.fitToPage = True
    ws.print_title_rows = f"{bas}:{bas}"

    # ---- Özet sayfası
    oz = wb.create_sheet("Özet")
    oz["A1"] = "ÖZET"
    oz["A1"].font = Font(size=14, bold=True)
    satir = 3

    def tablo(baslik, sayac, deger_baslik="Adet"):
        nonlocal satir
        oz.cell(satir, 1, baslik).font = Font(bold=True, color="FFFFFF")
        oz.cell(satir, 1).fill = BASLIK_DOLGU
        oz.cell(satir, 2, deger_baslik).font = Font(bold=True, color="FFFFFF")
        oz.cell(satir, 2).fill = BASLIK_DOLGU
        satir += 1
        for ad, adet in sayac:
            oz.cell(satir, 1, ad).border = KENAR
            oz.cell(satir, 2, adet).border = KENAR
            satir += 1
        satir += 1

    tablo("Toplam kaynak", [("Toplam", len(kaynaklar)),
                            ("Atölye", sum(1 for k in kaynaklar if not k.get("saha"))),
                            ("Saha", sum(1 for k in kaynaklar if k.get("saha")))])
    for anahtar, baslik in (("tip", "Kaynak tipine göre"), ("cap", "Çapa göre"), ("olcu", "Kaynak ölçüsüne göre"),
                            ("bolge", "Bölgeye göre"), ("malzeme", "Malzemeye göre"), ("wps", "WPS'e göre")):
        if anahtar not in [s for s, _ in sutunlar]:
            continue
        c = Counter((k.get("alanlar", {}).get(anahtar) or "(boş)") for k in kaynaklar)
        if len(c) > 1 or "(boş)" not in c:
            tablo(baslik, sorted(c.items(), key=lambda x: str(x[0])))
    if tur == "boru":
        ic = defaultdict(float)
        bilinmeyen = 0
        for k in kaynaklar:
            d = cap_inc(k.get("alanlar", {}).get("cap"))
            if d:
                ic["Saha" if k.get("saha") else "Atölye"] += d
            else:
                bilinmeyen += 1
        rows = [(a, round(v, 2)) for a, v in ic.items()]
        rows.append(("Toplam inç-çap", round(sum(ic.values()), 2)))
        if bilinmeyen:
            rows.append(("Çapı girilmemiş kaynak", bilinmeyen))
        tablo("İnç-çap (inch-dia)", rows, "Değer")
    oz.column_dimensions["A"].width = 30
    oz.column_dimensions["B"].width = 14

    if any(s.get("bom") for s in sayfa_bilgi):
        from kontrol import parca_kontrol
        pk = wb.create_sheet("Parça Kontrol")
        bas_ = ["Çizim No", "Çizim Adı", "Poz", "Adet", "Ürün No", "Tanım", "Malzeme", "Alt Çizim",
                "Kaynaklı?", "Verilen Kaynaklar", "Kaynak Sayısı", "Durum"]
        for j, a in enumerate(bas_, 1):
            c = pk.cell(1, j, a)
            c.font = Font(bold=True, color="FFFFFF")
            c.fill = BASLIK_DOLGU
            c.border = KENAR
        r = 2
        kirmizi = PatternFill("solid", fgColor="F8CBAD")
        sari = PatternFill("solid", fgColor="FFF2CC")
        yesil = PatternFill("solid", fgColor="E2EFDA")
        gri = PatternFill("solid", fgColor="EDEDED")
        for c in parca_kontrol(kaynaklar, sayfa_bilgi):
            for s_ in c["satirlar"]:
                vals = [c["cizim_no"], c["baslik"], s_["poz"], s_["adet"], s_["urun_no"], s_["tanim"], s_["malzeme"],
                        s_["cizim_var"], "Evet" if s_["kaynakli"] else "Hayır", ", ".join(s_["kaynaklar"]),
                        len(s_["kaynaklar"]), s_["durum"]]
                dolgu = (gri if not s_["kaynakli"] else kirmizi if s_["durum"].startswith("EKSİK")
                         else sari if s_["durum"].startswith("KONTROL") else yesil)
                for j, v in enumerate(vals, 1):
                    cc = pk.cell(r, j, v)
                    cc.border = KENAR
                    if j == len(vals):
                        cc.fill = dolgu
                r += 1
            pk.cell(r, 1, f"{c['cizim_no']}: {c['kaynak_sayisi']} kaynak numarası verildi; "
                          f"kaynaklı parça adedine göre en az {c['beklenen_min']} birleşim beklenir.").font = Font(italic=True)
            r += 2
        for j, gen in enumerate([12, 26, 6, 6, 14, 30, 20, 9, 9, 40, 9, 26], 1):
            pk.column_dimensions[get_column_letter(j)].width = gen
        pk.freeze_panes = "A2"

    buf = io.BytesIO()
    wb.save(buf)
    return buf.getvalue()


def _hex(h):
    return tuple(int(h[i:i + 2], 16) / 255 for i in (1, 3, 5))


def etiket_gruplari(kaynaklar):
    """Kutusu aynı yerde olan kaynakları tek kutuda (alt alta) toplar."""
    gruplar = []
    for k in kaynaklar:
        cx, cy = k["x"] + k.get("dx", 0), k["y"] + k.get("dy", 0)
        for g in gruplar:
            if math.hypot(g["cx"] - cx, g["cy"] - cy) < 1.5:
                g["k"].append(k)
                break
        else:
            gruplar.append({"cx": cx, "cy": cy, "k": [k]})
    return gruplar


def _f(v):
    return f"{v:.4f}".rstrip("0").rstrip(".")


def _pdf_metin(t):
    return t.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")


class AciklamaYazici:
    """Kaynak etiketlerini, örnek haritalardaki gibi düzenlenebilir PDF açıklaması olarak ekler:
    FreeText (callout, açık ok) + ek oklar için Line açıklaması. Adobe / Bluebeam'de taşınabilir."""

    def __init__(self, doc):
        self.doc = doc
        self.font = doc.get_new_xref()
        doc.update_object(self.font, "<</Type/Font/Subtype/Type1/BaseFont/Helvetica/Encoding/WinAnsiEncoding>>")
        self.sayac = 0

    def _nesne(self, sozluk, akis=None):
        x = self.doc.get_new_xref()
        self.doc.update_object(x, sozluk)
        if akis is not None:
            self.doc.update_stream(x, akis.encode("latin-1"))
        return x

    def _ekle(self, page, xref):
        t, v = self.doc.xref_get_key(page.xref, "Annots")
        if t == "array":
            self.doc.xref_set_key(page.xref, "Annots", v[:-1].rstrip() + f" {xref} 0 R]")
        elif t == "xref":
            ax = int(v.split()[0])
            arr = self.doc.xref_object(ax).strip()
            self.doc.update_object(ax, arr[:-1].rstrip() + f" {xref} 0 R]")
        else:
            self.doc.xref_set_key(page.xref, "Annots", f"[{xref} 0 R]")

    def grup(self, page, metinler, merkez, uclar, sinif, fs, saha=False):
        import uuid
        M = ~page.transformation_matrix  # ekran (sol-üst) -> PDF (sol-alt)
        yazi_hex, cizgi_hex = renk(sinif)
        yr, cr = _hex(yazi_hex), _hex(cizgi_hex)
        w, h = kutu_olcu(metinler, fs)
        cx, cy = merkez
        kutu = pymupdf.Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
        cagri_id = str(uuid.uuid4())
        tarih = pymupdf.get_pdf_now()
        rgb = lambda c: " ".join(_f(v) for v in c)
        # --- ana callout (ilk ok ucu)
        t0, dirsek, bag = kilavuz(uclar[0], merkez, w, h, fs)
        o1, o2 = ok_ucu(t0, dirsek, fs)
        P = lambda p: pymupdf.Point(p) * M
        kp = kutu * M  # PDF koordinatında kutu
        tum = pymupdf.Rect(kp)
        for p in (t0, dirsek, bag, o1, o2):
            tum |= P(p)
        tum = tum + (-2, -2, 2, 2)
        dolgu = (1, 1, 0.8) if saha else (1, 1, 1)
        ap = [f"{rgb(dolgu)} rg", f"{rgb(cr)} RG", "1 w", "0 J 0 j",
              f"{_f(P(t0).x)} {_f(P(t0).y)} m {_f(P(dirsek).x)} {_f(P(dirsek).y)} l {_f(P(bag).x)} {_f(P(bag).y)} l S",
              f"{_f(P(o1).x)} {_f(P(o1).y)} m {_f(P(t0).x)} {_f(P(t0).y)} l {_f(P(o2).x)} {_f(P(o2).y)} l S",
              f"{_f(kp.x0)} {_f(kp.y0)} {_f(kp.width)} {_f(kp.height)} re B",
              "BT", f"/Helv {_f(fs)} Tf", f"{rgb(yr)} rg"]
        for i, m in enumerate(metinler):
            tw = pymupdf.get_text_length(m, fontname="helv", fontsize=fs)
            p = P((cx - tw / 2, kutu.y0 + fs * (0.1 + 1.2 * i) + fs * 0.98))
            ap.append(f"1 0 0 1 {_f(p.x)} {_f(p.y)} Tm ({_pdf_metin(m)}) Tj")
        ap.append("ET")
        akis = "\n".join(ap)
        bbox = f"[{_f(tum.x0)} {_f(tum.y0)} {_f(tum.x1)} {_f(tum.y1)}]"
        apx = self._nesne(f"<</Type/XObject/Subtype/Form/BBox{bbox}/Matrix[1 0 0 1 0 0]"
                          f"/Resources<</Font<</Helv {self.font} 0 R>>>>/FormType 1>>", akis)
        rd = [kp.x0 - tum.x0, kp.y0 - tum.y0, tum.x1 - kp.x1, tum.y1 - kp.y1]
        icerik = "\r".join(metinler)
        ds = f"font: Helvetica,sans-serif {fs:.1f}pt; text-align:center; color:{yazi_hex.upper()} "
        cl = " ".join(_f(v) for p in (t0, dirsek, bag) for v in (P(p).x, P(p).y))
        sozluk = (f"<</Type/Annot/Subtype/FreeText/Rect{bbox}/CL[{cl}]/BS<</W 1/S/S>>"
                  f"/DA({rgb(yr)} rg /Helv {_f(fs)} Tf)/P {page.xref} 0 R/F 4/Contents({_pdf_metin(icerik)})/Q 1"
                  f"/C[{rgb(dolgu)}]/RD[{' '.join(_f(v) for v in rd)}]/AP<</N {apx} 0 R>>"
                  f"/NM({uuid.uuid4()})/IT/FreeTextCallout/LE/OpenArrow/DS({ds})"
                  f"/WMCallout({cagri_id})/WMRole/callout/T(Kaynak Haritasi)/Subj(Weld)"
                  f"/CreationDate({tarih})/M({tarih})>>")
        self._ekle(page, self._nesne(sozluk))
        # --- ek oklar
        for j, u in enumerate(uclar[1:], 1):
            t, d2, b2 = kilavuz(u, merkez, w, h, fs)
            hedef = dirsek  # ana kılavuzun dirseğine bağlan (örnek haritalardaki gibi)
            a1, a2 = ok_ucu(t, hedef, fs)
            r = pymupdf.Rect(P(t), P(t)) | P(hedef) | P(a1) | P(a2)
            r = r + (-3, -3, 3, 3)
            bb = f"[{_f(r.x0)} {_f(r.y0)} {_f(r.x1)} {_f(r.y1)}]"
            akis = "\n".join([f"{rgb(cr)} RG", "1 w",
                               f"{_f(P(t).x)} {_f(P(t).y)} m {_f(P(hedef).x)} {_f(P(hedef).y)} l S",
                               f"{_f(P(a1).x)} {_f(P(a1).y)} m {_f(P(t).x)} {_f(P(t).y)} l {_f(P(a2).x)} {_f(P(a2).y)} l S"])
            apx = self._nesne(f"<</Type/XObject/Subtype/Form/BBox{bb}/Matrix[1 0 0 1 0 0]/FormType 1>>", akis)
            L = f"{_f(P(t).x)} {_f(P(t).y)} {_f(P(hedef).x)} {_f(P(hedef).y)}"
            sozluk = (f"<</Type/Annot/Subtype/Line/L[{L}]/BS<</W 1/S/S>>/C[{rgb(cr)}]/IC[{rgb(cr)}]"
                      f"/P {page.xref} 0 R/F 4/Rect{bb}/AP<</N {apx} 0 R>>/NM({uuid.uuid4()})"
                      f"/LE[/OpenArrow/None]/WMLine({cagri_id}:{j})/T(Kaynak Haritasi)/Subj(Weld leader)"
                      f"/CreationDate({tarih})/M({tarih})/WMCallout({cagri_id})/WMRole/extra-leader>>")
            self._ekle(page, self._nesne(sozluk))


def _uclar(ks):
    uclar = []
    for k in ks:
        for t in [(k["x"], k["y"])] + [tuple(u) for u in k.get("ekuclar", [])]:
            if all(math.dist(t, v) >= 0.5 for v in uclar):
                uclar.append(t)
    return uclar


def harita_olustur(pdf_yolu, kaynaklar, boyut_carpani=1.0, aciklama=True):
    """aciklama=True: düzenlenebilir PDF açıklaması (örnek haritalardaki gibi);
    False: etiketler çizime kalıcı olarak işlenir."""
    doc = pymupdf.open(pdf_yolu)
    sayfa_kaynak = defaultdict(list)
    for k in kaynaklar:
        sayfa_kaynak[k.get("sayfa", 0)].append(k)
    yazici = AciklamaYazici(doc) if aciklama else None

    for sno, page in enumerate(doc):
        if not sayfa_kaynak.get(sno):
            continue
        # programın daha önce eklediği / içe aktarılan eski kaynak açıklamalarını kaldır
        for an in list(page.annots() or []):
            if (an.info.get("subject") or "").startswith("Weld"):
                page.delete_annot(an)
        fs = yazi_boyu(max(page.rect.width, page.rect.height)) * boyut_carpani
        gruplar = etiket_gruplari(sayfa_kaynak[sno])
        if yazici and page.rotation == 0:
            for g in gruplar:
                ks = g["k"]
                yazici.grup(page, [str(k.get("no", "?")) for k in ks], (g["cx"], g["cy"]), _uclar(ks),
                            ks[0].get("sinif"), fs, saha=any(k.get("saha") and not k.get("sinif") for k in ks))
            continue
        page.clean_contents()
        rot = page.rotation
        D = page.derotation_matrix
        cizgi = 1.0
        shape = page.new_shape()
        yazilar = []
        for g in gruplar:
            ks = g["k"]
            yazi_renk, cizgi_renk = renk(ks[0].get("sinif"))
            yr, cr = _hex(yazi_renk), _hex(cizgi_renk)
            metinler = [str(k.get("no", "?")) for k in ks]
            w, h = kutu_olcu(metinler, fs)
            cx, cy = g["cx"], g["cy"]
            for tip in _uclar(ks):
                t, dirsek, bag = kilavuz(tip, (cx, cy), w, h, fs)
                shape.draw_polyline([pymupdf.Point(*t) * D, pymupdf.Point(*dirsek) * D, pymupdf.Point(*bag) * D])
                shape.finish(color=cr, width=cizgi, closePath=False)
                o1, o2 = ok_ucu(t, dirsek, fs)
                shape.draw_polyline([pymupdf.Point(*o1) * D, pymupdf.Point(*t) * D, pymupdf.Point(*o2) * D])
                shape.finish(color=cr, width=cizgi, closePath=False)
            kutu = pymupdf.Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
            dolgu = (1, 1, 0.8) if any(k.get("saha") and not k.get("sinif") for k in ks) else (1, 1, 1)
            shape.draw_quad(kutu.quad * D)
            shape.finish(color=cr, fill=dolgu, width=cizgi)
            for i, m in enumerate(metinler):
                tw = pymupdf.get_text_length(m, fontname="helv", fontsize=fs)
                ty = kutu.y0 + fs * (0.1 + 1.2 * i) + fs * 0.98
                yazilar.append((cx - tw / 2, ty, m, yr))
        shape.commit()
        for tx, ty, m, yr in yazilar:
            page.insert_text(pymupdf.Point(tx, ty) * D, m, fontsize=fs, fontname="helv", color=yr, rotate=rot)
    buf = io.BytesIO()
    doc.save(buf, garbage=3, deflate=True)
    doc.close()
    return buf.getvalue()
