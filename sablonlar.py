"""Çizim türüne göre kaynak listesi sütunları."""

ORTAK_SON = [
    ("wps", "WPS No"),
    ("kaynakci", "Kaynakçı Sicil"),
    ("tarih", "Kaynak Tarihi"),
    ("ndt", "NDT (VT/PT/MT/RT/UT)"),
    ("sonuc", "Sonuç"),
    ("aciklama", "Açıklama"),
]

SABLONLAR = {  # sıra: açılır listedeki sıra (ilk = varsayılan)
    "celik": {
        "ad": "Çelik / Makine Ekipman",
        "onek": "FW",
        "saha_onek": "BW",
        "basamak": 3,
        # kaynak sınıfları: önek -> (ad, renk)
        "siniflar": {"FW": "Köşe kaynağı (FW)", "BW": "Alın kaynağı (BW)"},
        "sutunlar": [
            ("parca", "Birleşen Parçalar (Poz)"),
            ("tip", "Kaynak Tipi (Köşe/Alın/HV/V)"),
            ("olcu", "Kaynak Ölçüsü (a / s)"),
            ("uzunluk", "Uzunluk (mm)"),
            ("pozisyon", "Pozisyon (PA/PB/PF..)"),
            ("malzeme", "Malzeme"),
        ] + ORTAK_SON,
        "varsayilan": {"tip": "Köşe"},
    },
    "boru": {
        "ad": "Boru İzometrik",
        "onek": "W",
        "saha_onek": "FW",
        "sutunlar": [
            ("hat_no", "Hat No"),
            ("cap", "Çap (inç / DN)"),
            ("et", "Et Kal. / SCH"),
            ("tip", "Birleşim Tipi (BW/SW)"),
            ("parca", "Birleşim (Boru-Dirsek vb.)"),
            ("malzeme", "Malzeme"),
        ] + ORTAK_SON,
        "varsayilan": {"tip": "BW"},
    },
    "tank": {
        "ad": "Tank / Basınçlı Kap",
        "onek": "W",
        "saha_onek": "FW",
        "sutunlar": [
            ("bolge", "Bölge (Boyuna/Çevresel/Nozul/Kafa)"),
            ("nozul", "Nozul / Dikiş No"),
            ("et", "Et Kalınlığı (mm)"),
            ("uzunluk", "Uzunluk / Çap (mm)"),
            ("tip", "Kaynak Tipi"),
            ("malzeme", "Malzeme"),
        ] + ORTAK_SON,
        "varsayilan": {},
    },
}


def sablon(tur):
    return SABLONLAR.get(tur, SABLONLAR["boru"])
