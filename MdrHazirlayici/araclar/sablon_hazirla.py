"""Dolu örnek MDR formlarından boş şablon üretir (bir kez çalıştırılır).

- Tüm form alanlarının değerleri silinir.
- Form U-1A 2. sayfa, ASME BPVC VIII-1 2025 baskısındaki (07/25) metne güncellenir:
  "his/her employer" -> "the Inspector's employer" ve alt bilgi (07/21) -> (07/25).
Kullanım: python sablon_hazirla.py <U-1A ornek.pdf> <U-4 ornek.pdf> <cikti klasoru>
"""
import os
import sys

import pymupdf

METIN_2025 = (
    "VESSEL CODE, Section VIII, Division 1. By signing this certificate neither the Inspector nor the "
    "Inspector's employer makes any warranty, expressed or implied, concerning the pressure vessel "
    "described in this Manufacturer's Data Report. Furthermore, neither the Inspector nor the Inspector's "
    "employer shall be liable in any manner for any personal injury or property damage or a loss of any "
    "kind arising from or connected with this inspection.")


def alanlari_temizle(doc):
    for sayfa in doc:
        for a in list(sayfa.annots()):   # örnekten kalan üstü çizili işaretler vb.
            sayfa.delete_annot(a)
        for w in sayfa.widgets():
            for anahtar in ("V", "AP"):
                doc.xref_set_key(w.xref, anahtar, "null")
            ust = doc.xref_get_key(w.xref, "Parent")
            if ust[0] == "xref":
                doc.xref_set_key(int(ust[1].split()[0]), "V", "null")


def satirlara_bol(metin, fontsize, genislik):
    satirlar, simdi = [], ""
    for k in metin.split():
        aday = (simdi + " " + k).strip()
        if pymupdf.get_text_length(aday, "helv", fontsize) <= genislik:
            simdi = aday
        else:
            satirlar.append(simdi)
            simdi = k
    satirlar.append(simdi)
    return satirlar


def u1a_sayfa2_guncelle(sayfa):
    # eski satırları (y 298..330) ve alt bilgiyi sil (çizgiler/grafikler korunur)
    hedef = []
    for b in sayfa.get_text("dict")["blocks"]:
        for l in b.get("lines", []):
            t = "".join(s["text"] for s in l["spans"])
            x0, y0, x1, y1 = l["bbox"]
            if 297 < y0 < 330 and x0 < 60 or t.strip() == "(07/21)":
                hedef.append((pymupdf.Rect(l["bbox"]), t, l["spans"][0]["size"]))
    assert len(hedef) == 4, hedef
    for r, _, _ in hedef:
        sayfa.add_redact_annot(r, fill=False)
    sayfa.apply_redactions(images=pymupdf.PDF_REDACT_IMAGE_NONE,
                           graphics=pymupdf.PDF_REDACT_LINE_ART_NONE,
                           text=pymupdf.PDF_REDACT_TEXT_REMOVE)
    fs = 7.52
    genislik = 568.0 - 47.8
    satirlar = satirlara_bol(METIN_2025, fs, genislik)
    while len(satirlar) > 3:
        fs -= 0.1
        satirlar = satirlara_bol(METIN_2025, fs, genislik)
    taban = [298.9, 309.8, 320.6]
    for i, s in enumerate(satirlar):
        y = taban[i] + 7.0
        if i < len(satirlar) - 1:   # iki yana yasla
            kelimeler = s.split()
            dolu = sum(pymupdf.get_text_length(k, "helv", fs) for k in kelimeler)
            bosluk = (genislik - dolu) / max(1, len(kelimeler) - 1)
            x = 47.8
            for k in kelimeler:
                sayfa.insert_text((x, y), k, fontname="helv", fontsize=fs)
                x += pymupdf.get_text_length(k, "helv", fs) + bosluk
        else:
            sayfa.insert_text((47.8, y), s, fontname="helv", fontsize=fs)
    sayfa.insert_text((43.2, 372.0), "(07/25)", fontname="helv", fontsize=6.93)


def main(u1a, u4, cikti):
    os.makedirs(cikti, exist_ok=True)
    d = pymupdf.open(u1a)
    alanlari_temizle(d)
    u1a_sayfa2_guncelle(d[1])
    d.set_metadata({"title": "Form U-1A (ASME BPVC VIII-1 2025)", "producer": "MDR Hazirlayici"})
    d.save(os.path.join(cikti, "U-1A.pdf"), garbage=3, deflate=True)
    d = pymupdf.open(u4)
    alanlari_temizle(d)
    d.set_metadata({"title": "Form U-4 (ASME BPVC VIII-1 2025)", "producer": "MDR Hazirlayici"})
    d.save(os.path.join(cikti, "U-4.pdf"), garbage=3, deflate=True)


if __name__ == "__main__":
    main(*sys.argv[1:4])
