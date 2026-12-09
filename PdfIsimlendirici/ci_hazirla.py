"""CI: EXE'nin pencereli otomatik denemesi için örnek PDF klasörü ve kural dosyası hazırlar.
Kullanım: python ci_hazirla.py KLASOR"""
import os
import sys

import pymupdf

from test_motor import FATURA, IRSALIYE, pdf_yap

hedef = sys.argv[1]
pdf = os.path.join(hedef, "pdf")
os.makedirs(pdf, exist_ok=True)
pdf_yap(os.path.join(pdf, "belge1.pdf"), FATURA)
pdf_yap(os.path.join(pdf, "belge2.pdf"), IRSALIYE)

# Taranmış belge: yazı yalnızca resim olarak var
d = pymupdf.open()
s = d.new_page()
s.insert_htmlbox(pymupdf.Rect(50, 50, 550, 400),
                 "<p style='font-size:28px'>İRSALİYE</p><p style='font-size:20px'>Belge No: TRS-4521</p>"
                 "<p style='font-size:20px'>Düzenleme Tarihi: 21.11.2025</p>")
pix = s.get_pixmap(dpi=200)
t = pymupdf.open()
t.new_page(width=s.rect.width, height=s.rect.height).insert_image(s.rect, stream=pix.tobytes("png"))
t.save(os.path.join(pdf, "taranmis3.pdf"))

with open(os.path.join(hedef, "kural.txt"), "w", encoding="utf-8") as f:
    f.write("irsaliye => IRS_{etiket:Belge No}_{tarih|bicim:YYYY-AA-GG}\n"
            "fatura => FAT_{etiket:Fatura No}_{tarih:Fatura Tarihi|bicim:YYYY-AA-GG}\n")
print("hazır:", os.listdir(pdf))
