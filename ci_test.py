"""Derleme öncesi hızlı test: örnek çizimlerde tespit, Excel ve numaralı PDF üretimi."""
import pymupdf

import tespit
from cikti import excel_olustur, harita_olustur

for tur, dosya, en_az in [("celik", "ornekler/ornek_celik.pdf", 4), ("boru", "ornekler/ornek_boru_izometrik.pdf", 8),
                          ("tank", "ornekler/ornek_tank.pdf", 8)]:
    k, bilgi, sb = tespit.tespit_et(dosya, tur)
    assert len(k) >= en_az, f"{tur}: {len(k)} kaynak bulundu, en az {en_az} bekleniyordu"
    tespit.numarala(k, "FW", "BW", basamak=3, sayfa_basina=True)
    assert excel_olustur(k, tur, bilgi, sb)[:2] == b"PK"
    pdf = harita_olustur(dosya, k)
    geri = tespit.mevcut_harita(pymupdf.open(stream=pdf, filetype="pdf")[0])
    print(f"{tur}: {len(k)} kaynak, PDF'ten geri okunan {len(geri)}")
    if tur != "tank":  # döndürülmüş sayfada etiketler çizime işlenir, açıklama değil
        assert len(geri) == len(k)
print("TEST TAMAM")
