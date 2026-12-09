"""PDF İsimlendirici - motor.

PDF'ten metin çıkarır (gerekirse Windows'un yerleşik OCR'ı ile) ve kullanıcının
yazdığı kurallara (koşul => şablon) göre yeni dosya adı üretir.

Kural satırı:   [KOŞUL =>] ŞABLON
  KOŞUL : metinde geçmesi gereken ifadeler, '+' ile birleşir. '!' ile başlayan ifade geçmemeli.
          ör.  İRSALİYE + !İADE  =>  ...
  ŞABLON: düz yazı ve {alan} parçaları.  ör.  Fatura_{etiket:Fatura No}_{tarih:Fatura Tarihi|bicim:YYYY-AA-GG}
"""
from __future__ import annotations

import datetime as _dt
import re
from dataclasses import dataclass, field

# --------------------------------------------------------------------------- metin yardımcıları

_KATLA = str.maketrans({
    "İ": "i", "I": "i", "ı": "i", "Ş": "s", "ş": "s", "Ğ": "g", "ğ": "g",
    "Ü": "u", "ü": "u", "Ö": "o", "ö": "o", "Ç": "c", "ç": "c",
})


def katla(s: str) -> str:
    """Büyük/küçük harf ve Türkçe karakter farkını yok sayan karşılaştırma anahtarı.
    Harf sayısını değiştirmez; böylece katlanmış metindeki konumlar asıl metinde de geçerlidir."""
    s = s.translate(_KATLA)
    return "".join(c.lower() if len(c.lower()) == 1 else c for c in s)


def tr_buyuk(s: str) -> str:
    return s.replace("i", "İ").replace("ı", "I").upper()


def tr_kucuk(s: str) -> str:
    return s.replace("I", "ı").replace("İ", "i").lower()


def tr_baslik(s: str) -> str:
    return " ".join(tr_buyuk(k[:1]) + tr_kucuk(k[1:]) for k in s.split(" "))


_ASCII = str.maketrans({"İ": "I", "ı": "i", "Ş": "S", "ş": "s", "Ğ": "G", "ğ": "g",
                        "Ü": "U", "ü": "u", "Ö": "O", "ö": "o", "Ç": "C", "ç": "c"})

_YASAK = re.compile(r'[\\/:*?"<>|\x00-\x1f]')
_AYRILMIS = {"CON", "PRN", "AUX", "NUL", *(f"COM{i}" for i in range(1, 10)), *(f"LPT{i}" for i in range(1, 10))}


def dosya_adi_temizle(ad: str, en_uzun: int = 150) -> str:
    """Windows'ta geçersiz karakterleri ayıklar; boşlukları sadeleştirir."""
    ad = _YASAK.sub(lambda m: "-" if m.group() in "/\\" else ("" if m.group() < " " else "_"), ad)
    ad = re.sub(r"\s+", " ", ad).strip()
    ad = re.sub(r" *_[_ ]*", "_", ad)
    ad = ad[:en_uzun].rstrip(" .")
    ad = ad.lstrip(" .")
    if ad.split(".")[0].upper() in _AYRILMIS:
        ad = "_" + ad
    return ad


# --------------------------------------------------------------------------- hazır desenler

_AYLAR = ["ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik"]
_TARIH_RE = re.compile(
    r"(?<!\d)(?:(\d{1,2})[./\-](\d{1,2})[./\-](\d{4}|\d{2})|(\d{4})[./\-](\d{1,2})[./\-](\d{1,2}))(?!\d)"
    r"|(?<!\d)(\d{1,2})\s+(Ocak|Şubat|Subat|Mart|Nisan|Mayıs|Mayis|Haziran|Temmuz|Ağustos|Agustos|Eylül|Eylul|"
    r"Ekim|Kasım|Kasim|Aralık|Aralik)\s+(\d{4})(?!\d)", re.IGNORECASE)

HAZIR = {
    "tarih": _TARIH_RE,
    "tckn": re.compile(r"(?<!\d)[1-9]\d{10}(?!\d)"),
    "vkn": re.compile(r"(?<!\d)\d{10}(?!\d)"),
    "iban": re.compile(r"TR\s?\d{2}(?:\s?[0-9A-Z]{4}){5}\s?\d{2}", re.IGNORECASE),
    "tutar": re.compile(r"(?<![\d.,])\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})(?![\d])|(?<![\d.,])\d+(?:[.,]\d{1,2})(?!\d)"),
    "efatura": re.compile(r"(?<![A-Z0-9])[A-Z0-9ÇĞİÖŞÜ]{3}20\d{2}\d{9}(?!\d)"),
    "eposta": re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+"),
    "telefon": re.compile(r"(?:\+90[\s-]?|0)?\(?\d{3}\)?[\s-]?\d{3}[\s-]?\d{2}[\s-]?\d{2}(?!\d)"),
    "plaka": re.compile(r"(?<![\dA-Z])(?:0[1-9]|[1-7]\d|8[01])\s?[A-Z]{1,3}\s?\d{2,5}(?!\d)"),
    "sayi": re.compile(r"\d+(?:[.,]\d+)*"),
}
HAZIR_ACIKLAMA = {
    "tarih": "Tarih (12.05.2024, 2024-05-12, 12 Mayıs 2024)",
    "tckn": "T.C. Kimlik No (11 hane)",
    "vkn": "Vergi Kimlik No (10 hane)",
    "iban": "IBAN (TR...)",
    "tutar": "Tutar (1.234,56)",
    "efatura": "e-Fatura / e-Arşiv numarası (ABC2024000000123)",
    "eposta": "E-posta adresi",
    "telefon": "Telefon numarası",
    "plaka": "Araç plakası (34 ABC 123)",
    "sayi": "İlk sayı",
}


def tarih_coz(s: str) -> _dt.date | None:
    m = _TARIH_RE.search(s)
    if not m:
        return None
    g = m.groups()
    try:
        if g[0]:
            y = int(g[2]); y += 2000 if y < 100 else 0
            return _dt.date(y, int(g[1]), int(g[0]))
        if g[3]:
            return _dt.date(int(g[3]), int(g[4]), int(g[5]))
        return _dt.date(int(g[8]), _AYLAR.index(katla(g[7])) + 1, int(g[6]))
    except (ValueError, IndexError):
        return None


def tarih_bicimle(d: _dt.date, bicim: str) -> str:
    s = bicim.upper()
    for k, v in (("YYYY", f"{d.year:04d}"), ("YY", f"{d.year % 100:02d}"), ("AA", f"{d.month:02d}"),
                 ("GG", f"{d.day:02d}"), ("AY", tr_baslik(["Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
                                                         "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım",
                                                         "Aralık"][d.month - 1]))):
        s = s.replace(k, "\x00" + v + "\x01")  # yerleştirilen değer tekrar değiştirilmesin
    return re.sub(r"[\x00\x01]", "", s)


# --------------------------------------------------------------------------- şablon ayrıştırma

ALAN_TURLERI = {"etiket", "arasi", "satir", "desen", "eskiad", "sira", "sayfa", "bugun", "metin", *HAZIR}
DEGISTIRICILER = {"kelime", "ilk", "son", "buyuk", "kucuk", "baslik", "ascii", "bosluk", "bicim", "sil",
                  "varsayilan", "rakam", "kacinci"}


class SablonHatasi(Exception):
    pass


@dataclass
class Alan:
    tur: str
    param: str = ""
    degistiriciler: list[tuple[str, str]] = field(default_factory=list)
    ham: str = ""

    @property
    def etiket(self) -> str:
        """Kullanıcıya gösterilecek kısa ad (eksik alan mesajlarında)."""
        return self.param if self.param and self.tur in ("etiket",) else (
            f"{self.tur}:{self.param}" if self.param else self.tur)


def _ad(s: str) -> str:
    return katla(s.strip())


def alan_coz(ic: str) -> Alan:
    parcalar = ic.split("|")
    mods: list[tuple[str, str]] = []
    # sondan başlayarak tanınan değiştiricileri ayır; kalanlar ana kısma aittir (desendeki | için)
    while len(parcalar) > 1:
        ad, _, arg = parcalar[-1].partition(":")
        if _ad(ad) in DEGISTIRICILER:
            mods.insert(0, (_ad(ad), arg.strip()))
            parcalar.pop()
        else:
            break
    ana = "|".join(parcalar)
    tur, _, param = ana.partition(":")
    tur = _ad(tur)
    if tur not in ALAN_TURLERI:
        raise SablonHatasi(f"Bilinmeyen alan türü: '{tur}' ({{{ic}}})")
    param = param if tur == "desen" else param.strip()
    if tur == "desen":
        try:
            re.compile(param)
        except re.error as e:
            raise SablonHatasi(f"Desen hatalı: {param}  ({e})")
    if tur in ("etiket", "arasi", "desen") and not param.strip():
        raise SablonHatasi(f"'{tur}' alanı için bir değer yazılmalı: {{{ic}}}")
    if tur == "arasi" and ".." not in param:
        raise SablonHatasi(f"'arasi' iki ifade ister, '..' ile ayırın: {{arasi:Sayın..Adres}}")
    return Alan(tur, param, mods, ic)


def sablon_coz(sablon: str) -> list[str | Alan]:
    """'A_{etiket:X|ilk:5}_B' -> ['A_', Alan, '_B'].  Desen içindeki {3} gibi süslü parantezler desteklenir."""
    sonuc: list[str | Alan] = []
    i, duz = 0, ""
    while i < len(sablon):
        c = sablon[i]
        if c == "{":
            derinlik, j = 1, i + 1
            while j < len(sablon) and derinlik:
                if sablon[j] == "{":
                    derinlik += 1
                elif sablon[j] == "}":
                    derinlik -= 1
                j += 1
            if derinlik:
                raise SablonHatasi("Kapanmamış '{' var: " + sablon[i:])
            if duz:
                sonuc.append(duz); duz = ""
            sonuc.append(alan_coz(sablon[i + 1:j - 1]))
            i = j
        elif c == "}":
            raise SablonHatasi("Fazladan '}' var")
        else:
            duz += c
            i += 1
    if duz:
        sonuc.append(duz)
    return sonuc


@dataclass
class Kural:
    satir_no: int
    kosul_var: list[str]
    kosul_yok: list[str]
    sablon: str
    parcalar: list

    def uyar_mi(self, katli_metin: str) -> bool:
        return all(katla(k) in katli_metin for k in self.kosul_var) and \
            not any(katla(k) in katli_metin for k in self.kosul_yok)

    @property
    def aciklama(self) -> str:
        k = [*self.kosul_var, *("!" + x for x in self.kosul_yok)]
        return f"{self.satir_no}. satır" + (f" ({' + '.join(k)})" if k else "")


def kurallari_coz(metin: str) -> list[Kural]:
    """Kural metnini çözer. Hatalıysa satır numarasıyla SablonHatasi verir."""
    kurallar = []
    for no, satir in enumerate(metin.splitlines(), 1):
        s = satir.strip()
        if not s or s.startswith("#"):
            continue
        var, yok = [], []
        if "=>" in s:
            kosul, s = (x.strip() for x in s.split("=>", 1))
            for t in kosul.split("+"):
                t = t.strip().strip('"').strip()
                if not t or t == "*":
                    continue
                if t.startswith("!"):
                    t = t[1:].strip().strip('"').strip()
                    if t:
                        yok.append(t)
                else:
                    var.append(t)
        if not s:
            raise SablonHatasi(f"{no}. satır: '=>' işaretinden sonra şablon yazılmamış")
        try:
            parcalar = sablon_coz(s)
        except SablonHatasi as e:
            raise SablonHatasi(f"{no}. satır: {e}") from None
        kurallar.append(Kural(no, var, yok, s, parcalar))
    if not kurallar:
        raise SablonHatasi("Hiç kural yazılmamış")
    return kurallar


# --------------------------------------------------------------------------- değer bulma

_AYRAC = " \t:=-–—#.№)"


def _etiket_re(etiket: str) -> re.Pattern:
    kelimeler = katla(etiket).split()
    return re.compile(r"\s*".join(re.escape(k) for k in kelimeler))


def _satir_degeri(metin: str, bas: int) -> str:
    """Etiketin bittiği yerden sonraki değeri al: aynı satırın kalanı, boşsa sonraki dolu satır."""
    n = len(metin)
    while bas < n and metin[bas] in _AYRAC:
        bas += 1
    son = metin.find("\n", bas)
    son = n if son < 0 else son
    deger = metin[bas:son]
    deger = re.split(r"\s{3,}|\t", deger.strip())[0] if deger.strip() else ""  # tablo sütununda kes
    if deger.strip():
        return deger.strip()
    for satir in metin[son:].splitlines():
        if satir.strip():
            return re.split(r"\s{3,}|\t", satir.strip().lstrip(":=-–— "))[0].strip()
    return ""


def _etiket_konumlari(metin: str, katli: str, etiket: str) -> list[int]:
    return [m.end() for m in _etiket_re(etiket).finditer(katli)]


def _bul(alan: Alan, metin: str, katli: str, baglam: dict, kacinci: int) -> str | None:
    t, p = alan.tur, alan.param
    if t == "metin":
        return p
    if t == "eskiad":
        return baglam.get("eskiad", "")
    if t == "sira":
        basamak = int(p) if p.isdigit() else 1
        return str(baglam.get("sira", 1)).zfill(basamak)
    if t == "sayfa":
        return str(baglam.get("sayfa", ""))
    if t == "bugun":
        return tarih_bicimle(_dt.date.today(), p or "YYYY-AA-GG")
    if t == "etiket":
        bulunan = [d for d in (_satir_degeri(metin, k) for k in _etiket_konumlari(metin, katli, p)) if d]
        return bulunan[kacinci - 1] if len(bulunan) >= kacinci else None
    if t == "arasi":
        a, b = (x.strip() for x in p.split("..", 1))
        bulunan = []
        for m in _etiket_re(a).finditer(katli):
            mb = _etiket_re(b).search(katli, m.end())
            if mb:
                d = re.sub(r"\s+", " ", metin[m.end():mb.start()]).strip(_AYRAC + "\n")
                if d:
                    bulunan.append(d)
        return bulunan[kacinci - 1] if len(bulunan) >= kacinci else None
    if t == "satir":
        satirlar = [s.strip() for s in metin.splitlines() if s.strip()]
        try:
            n = int(p or "1")
            return satirlar[n - 1 if n > 0 else n]
        except (ValueError, IndexError):
            return None
    if t == "desen":
        bulunan = []
        for m in re.finditer(p, metin, re.IGNORECASE | re.MULTILINE):
            d = next((g for g in m.groups() if g), None) if m.groups() else m.group()
            if d and d.strip():
                bulunan.append(d.strip())
        return bulunan[kacinci - 1] if len(bulunan) >= kacinci else None
    if t in HAZIR:
        desen = HAZIR[t]
        if p:  # etiketten sonraki ilk eşleşme (300 karakter içinde)
            bulunan = []
            for k in _etiket_konumlari(metin, katli, p):
                m = desen.search(metin[k:k + 300])
                if m:
                    bulunan.append(m.group())
        else:
            bulunan = [m.group() for m in desen.finditer(metin)]
        return bulunan[kacinci - 1].strip() if len(bulunan) >= kacinci else None
    return None


def _uygula(deger: str, mods: list[tuple[str, str]], tur: str) -> str:
    for ad, arg in mods:
        if ad == "kelime":
            kel = deger.split()
            a, _, b = arg.partition("-")
            try:
                i = int(a or "1"); j = int(b) if b else i
                deger = " ".join(kel[i - 1:j])
            except ValueError:
                pass
        elif ad == "ilk" and arg.isdigit():
            deger = deger[:int(arg)]
        elif ad == "son" and arg.isdigit():
            deger = deger[-int(arg):]
        elif ad == "buyuk":
            deger = tr_buyuk(deger)
        elif ad == "kucuk":
            deger = tr_kucuk(deger)
        elif ad == "baslik":
            deger = tr_baslik(tr_kucuk(deger))
        elif ad == "ascii":
            deger = deger.translate(_ASCII)
        elif ad == "bosluk":
            deger = re.sub(r"\s+", arg, deger.strip())
        elif ad == "rakam":
            deger = re.sub(r"\D", "", deger)
        elif ad == "sil":
            for s in arg.split(","):
                if s:
                    deger = re.sub(re.escape(s), "", deger, flags=re.IGNORECASE)
            deger = deger.strip()
        elif ad == "bicim":
            d = tarih_coz(deger)
            if d:
                deger = tarih_bicimle(d, arg or "YYYY-AA-GG")
    return deger


YOK = "YOK"


@dataclass
class Sonuc:
    yeni_ad: str | None          # uzantısız; None = hiçbir kural uymadı / hata
    kural: Kural | None
    eksik: list[str]             # bulunamayan alanlar
    hata: str = ""


def ad_uret(metin: str, kurallar: list[Kural], baglam: dict) -> Sonuc:
    katli = katla(metin)
    kural = next((k for k in kurallar if k.uyar_mi(katli)), None)
    if kural is None:
        return Sonuc(None, None, [], "Hiçbir kuralın koşulu uymadı")
    parcalar, eksik = [], []
    for p in kural.parcalar:
        if isinstance(p, str):
            parcalar.append(p)
            continue
        mods = dict(p.degistiriciler)
        kacinci = int(mods["kacinci"]) if mods.get("kacinci", "").isdigit() else 1
        d = _bul(p, metin, katli, baglam, kacinci)
        if d is not None:
            d = _uygula(d, p.degistiriciler, p.tur)
        if not d:
            if "varsayilan" in mods:
                d = mods["varsayilan"]
            else:
                eksik.append(p.etiket)
                d = YOK
        parcalar.append(d)
    ad = dosya_adi_temizle("".join(parcalar))
    if not ad:
        return Sonuc(None, kural, eksik, "Oluşan ad boş")
    return Sonuc(ad, kural, eksik)


def benzersiz(ad: str, kullanilan: set[str]) -> str:
    """'ad' kullanılmışsa 'ad_2', 'ad_3'... döndürür. kullanilan küme küçük harfli adları tutar."""
    aday, n = ad, 2
    while katla(aday) in kullanilan:
        aday = f"{ad}_{n}"; n += 1
    kullanilan.add(katla(aday))
    return aday


# --------------------------------------------------------------------------- PDF metni

OCR_ESIGI = 25  # sayfada bundan az harf varsa taranmış sayılır


def metin_cikar(yol: str, en_cok_sayfa: int = 3, ocr: bool = True) -> tuple[str, int, int]:
    """(metin, toplam sayfa, OCR yapılan sayfa sayısı)"""
    import pymupdf
    with pymupdf.open(yol) as doc:
        if doc.needs_pass:
            raise RuntimeError("PDF şifreli")
        parcalar, ocr_sayisi = [], 0
        for i, sayfa in enumerate(doc):
            if en_cok_sayfa and i >= en_cok_sayfa:
                break
            t = sayfa.get_text("text", sort=True)
            if ocr and len(re.sub(r"\W", "", t)) < OCR_ESIGI:
                import ocr as _ocr
                try:
                    t2 = _ocr.sayfa_oku(sayfa)
                except Exception:
                    if t.strip():  # OCR olmadı ama sayfada biraz yazı var: onunla devam et
                        parcalar.append(t)
                        continue
                    raise
                if len(t2.strip()) > len(t.strip()):
                    t = t2
                ocr_sayisi += 1
            parcalar.append(t)
        return "\n".join(parcalar), doc.page_count, ocr_sayisi
