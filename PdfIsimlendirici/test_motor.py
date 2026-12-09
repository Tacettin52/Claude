"""Motor testi (derleme öncesi CI'da ve yerelde çalışır; OCR gerekmez)."""
import os
import sys
import tempfile

import pymupdf

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import motor  # noqa: E402

FATURA = """ACME Yapı Malzemeleri A.Ş.
E-FATURA
Sayın: Yılmaz İnşaat Ltd. Şti.
Adres: Atatürk Cad. No:5 Kadıköy / İSTANBUL
Vergi No: 1234567890
Fatura No: ABC2024000000123
Fatura Tarihi: 05/03/2024
ETTN: 1a2b3c4d
Genel Toplam: 12.345,67 TL
IBAN: TR12 0006 4000 0011 2345 6789 01
"""
IRSALIYE = """İRSALİYE
Belge No :  IRS-778
Düzenleme Tarihi
14 Şubat 2025
Alıcı Firma: Deniz Lojistik
"""


def pdf_yap(yol, metin):
    d = pymupdf.open()
    s = d.new_page()
    s.insert_htmlbox(pymupdf.Rect(40, 40, 560, 800), "<pre style='font-size:11px'>" + metin + "</pre>")
    d.save(yol)


def kontrol(ad, beklenen):
    assert ad == beklenen, f"\n  beklenen: {beklenen!r}\n  bulunan : {ad!r}"
    print("  ok:", ad)


def main():
    tmp = tempfile.mkdtemp()
    f, i = os.path.join(tmp, "f.pdf"), os.path.join(tmp, "i.pdf")
    pdf_yap(f, FATURA)
    pdf_yap(i, IRSALIYE)
    mf, n, o = motor.metin_cikar(f, ocr=False)
    mi, _, _ = motor.metin_cikar(i, ocr=False)
    assert n == 1 and o == 0
    assert "Fatura No" in mf, mf

    def uret(kurallar, metin, **b):
        r = motor.ad_uret(metin, motor.kurallari_coz(kurallar), {"eskiad": "eski", "sira": 7, "sayfa": 1, **b})
        return r

    print("Fatura:")
    kontrol(uret("{etiket:Fatura No}_{tarih:Fatura Tarihi|bicim:YYYY-AA-GG}", mf).yeni_ad, "ABC2024000000123_2024-03-05")
    kontrol(uret("{efatura}", mf).yeni_ad, "ABC2024000000123")
    kontrol(uret("{arasi:Sayın..Adres|kelime:1|buyuk}", mf).yeni_ad, "YILMAZ")
    kontrol(uret("{etiket:sayin|ascii|bosluk:_}", mf).yeni_ad, "Yilmaz_Insaat_Ltd._Sti")
    kontrol(uret("{vkn}-{tutar:genel toplam}", mf).yeni_ad, "1234567890-12.345,67")
    kontrol(uret("{satir:1|kelime:1-2}", mf).yeni_ad, "ACME Yapı")
    kontrol(uret("{etiket:fatura tarihi|bicim:GG AY YYYY}", mf).yeni_ad, "05 Mart 2024")
    kontrol(uret("{sira:3}_{eskiad}", mf).yeni_ad, "007_eski")
    kontrol(uret(r"{desen:Vergi No:\s*(\d{4})}", mf).yeni_ad, "1234")
    kontrol(uret("{iban|rakam|son:4}", mf).yeni_ad, "8901")
    r = uret("{etiket:Sipariş No}_{etiket:Fatura No}", mf)
    kontrol(r.yeni_ad, "YOK_ABC2024000000123"); assert r.eksik == ["Sipariş No"], r.eksik
    kontrol(uret("{etiket:Sipariş No|varsayilan:SIPARISSIZ}", mf).yeni_ad, "SIPARISSIZ")

    print("Koşullu kurallar:")
    kurallar = ("# yorum satırı\n"
                "irsaliye => IRS_{etiket:Belge No}_{tarih:Düzenleme Tarihi|bicim:YYYY-AA-GG}\n"
                "fatura + !iade => FAT_{etiket:Fatura No}\n"
                "DIGER_{sira}")
    rf, ri = uret(kurallar, mf), uret(kurallar, mi)
    kontrol(rf.yeni_ad, "FAT_ABC2024000000123"); assert rf.kural.satir_no == 3
    kontrol(ri.yeni_ad, "IRS_IRS-778_2025-02-14")  # değer sonraki satırda, Türkçe ay adı
    kontrol(uret(kurallar, "bambaşka bir belge").yeni_ad, "DIGER_7")
    assert uret("fatura => X", "hiç uymayan").yeni_ad is None

    print("Hatalar ve yardımcılar:")
    for kotu in ["{bilinmeyen}", "{etiket}", "{desen:([}", "{arasi:Sayın}", "a}", "{etiket:x", "x =>"]:
        try:
            motor.kurallari_coz(kotu)
            raise AssertionError("hata bekleniyordu: " + kotu)
        except motor.SablonHatasi as e:
            print("  ok hata:", e)
    kontrol(motor.dosya_adi_temizle(' a/b:c*?"<>|  d. '), "a-b_c_d")
    kontrol(motor.dosya_adi_temizle("CON"), "_CON")
    k = set()
    kontrol([motor.benzersiz("x", k) for _ in range(3)], ["x", "x_2", "x_3"])
    kontrol(motor.katla("İSTANBUL Işık"), "istanbul isik")
    print("MOTOR TEST TAMAM")


if __name__ == "__main__":
    main()
