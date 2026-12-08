"""Parça kontrol listesi: BOM'daki kaynaklı her poz için verilen kaynak numaralarını sayar."""
import re


def poz_listesi(metin):
    """'Poz 6 + Poz 1', '6+1', 'Poz 6, 2' → ['6', '1']"""
    metin = metin or ""
    if "poz" in metin.lower():
        return re.findall(r"(?i)poz\.?\s*(\w+)", metin) + re.findall(r"(?i)(?:\+|,|/)\s*(\d+\w?)\b(?!\s*mm)", metin)
    return re.findall(r"\b(\d{1,3}[a-zA-Z]?)\b", metin)


def parca_kontrol(kaynaklar, sayfa_bilgi):
    """Her sayfa için [{poz, adet, tanim, malzeme, cizim_var, kaynakli, kaynaklar:[no], durum}]"""
    sonuc = []
    for i, sb in enumerate(sayfa_bilgi or []):
        bom = sb.get("bom") or {}
        atama = {}
        for k in kaynaklar:
            if k.get("sayfa") != i:
                continue
            for p in set(poz_listesi(k.get("alanlar", {}).get("parca"))):
                atama.setdefault(p, []).append(str(k.get("no", "")))
        satirlar = []
        for poz, b in bom.items():
            nolar = sorted(atama.get(poz, []))
            if not b.get("kaynakli"):
                durum = "Kaynak dışı"
            elif not nolar:
                durum = "EKSİK – kaynak atanmadı"
            elif len(nolar) < b.get("adet_n", 1):
                durum = f"KONTROL – {b.get('adet_n')} adet, {len(nolar)} kaynak"
            else:
                durum = "Tamam"
            satirlar.append(dict(poz=poz, adet=b.get("adet_n", 1), urun_no=b.get("urun_no", ""),
                                 tanim=b.get("tanim", ""), malzeme=b.get("malzeme", ""),
                                 cizim_var=b.get("cizim_var", ""), kaynakli=bool(b.get("kaynakli")),
                                 kaynaklar=nolar, durum=durum))
        kaynakli_adet = sum(s["adet"] for s in satirlar if s["kaynakli"])
        sonuc.append(dict(cizim_no=sb.get("cizim_no", ""), baslik=sb.get("baslik", ""), satirlar=satirlar,
                          beklenen_min=max(0, kaynakli_adet - 1),
                          kaynak_sayisi=sum(1 for k in kaynaklar if k.get("sayfa") == i)))
    return sonuc
