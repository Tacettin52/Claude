"""MDR Hazırlayıcı - basınçlı kap çizimleri ve hesap raporundan ASME BPVC VIII-1 (2025)
Manufacturer's Data Report hazırlar: U-1, U-1A, U-1B, U-1P, U-2, U-2A, U-3, U-3A, U-3P, U-4, U-5, U-5B."""
from __future__ import annotations

import json
import os
import queue
import subprocess
import sys
import threading
import time
import traceback
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import cikar  # noqa: E402
import form_esleme  # noqa: E402
import form_katalog  # noqa: E402
import formlar  # noqa: E402
import kurallar  # noqa: E402
import pdfmetin  # noqa: E402
from model import (ALANLAR, FIRMA_ALANLARI, FLANS_SUTUNLARI, NOZUL_SUTUNLARI, Nozul,  # noqa: E402
                   Proje)

UYGULAMA = "MDR Hazırlayıcı"
SURUM = "1.2"
VERI_KLASORU = os.path.join(os.environ.get("APPDATA") or os.path.expanduser("~"), "MdrHazirlayici")
FIRMA_DOSYASI = os.path.join(VERI_KLASORU, "firma.json")
AYAR_DOSYASI = os.path.join(VERI_KLASORU, "ayarlar.json")
GUNLUK = os.path.join(VERI_KLASORU, "gunluk.txt")

VARSAYILAN_FIRMA = {"kod_baski": "2025", "yetki_tipi": "U"}

YARDIM = """NASIL KULLANILIR?

1) "+ Çizim PDF" ile genel montaj ve detay çizimlerini, "+ Hesap raporu" ile dayanım hesabını
   (PV Elite, COMPRESS vb. PDF çıktısı) ekleyin.
2) "Oku ve formu doldur" deyin. Sayfalar okunurken ilerleme altta görünür.
3) Sekmelerde bulunan değerleri kontrol edin. Her alanın yanında nereden geldiği yazar:
     çizim: dosya s.N   - çizimden okundu (öncelikli kaynak)
     hesap: dosya s.N   - hesap raporundan okundu
     kural: ...         - ASME kuralıyla türetildi (ör. E ve RT'den Table UW-12 dikiş tipi)
     ayar               - Firma sekmesindeki sabit bilgi
     elle               - sizin yazdığınız
   Turuncu: çizim ile hesap farklı. Kırmızı: zorunlu alan boş.
4) "Kontroller (ASME)" sekmesi UG-16, UG-46, UG-99, Table UW-12, Table W-3 gibi maddelere göre
   eksik ve hatalı bilgileri listeler.
5) Alttaki "Form" listesinden raporun formunu seçin (Appendix W'deki tüm VIII-1 formları):
     U-1  tam form (çok hazneli, ceketli kaplar, eşanjörler)   U-1A tek hazneli kaplar (alternatif)
     U-1B grafit ekipman ek raporu                             U-1P plakalı eşanjör
     U-2 / U-2A kısmi data raporu (kap parçası)                U-3 / U-3A / U-3P UM damgalı kaplar
     U-4  ek sayfa (Supplementary Sheet)                       U-5 / U-5B gövde-boru eşanjör ek sayfası
   Şablonlar ASME'nin yayımladığı resmî doldurulabilir formlardır (2025 baskısındaki revizyonlar).
6) "Form alanları" sekmesi seçilen formun TÜM alanlarını, otomatik değerleriyle listeler. Boş kalan
   ya da değiştirmek istediğiniz alanı çift tıklayıp elle yazın (proje dosyasıyla kaydedilir).
7) "MDR PDF oluştur": seçilen form ve gerekirse Form U-4 üretilir. Alana sığmayan bilgi, Appendix W,
   W-1(d)'ye göre "See U-4" yazılarak U-4'e ilgili madde numarasıyla taşınır.

İPUÇLARI
  * Çizim numaraları dosya adından da okunur (ör. DHB-4671-01-01-1100-R4.pdf).
  * Firma bilgilerini bir kez yazıp "Varsayılan olarak kaydet" deyin; her projede otomatik gelir.
  * Projeyi kaydedip (.mdr.json) daha sonra açabilirsiniz.
  * İmza ve tarih yerleri boş bırakılır (Yetkili Temsilci ve Müfettiş imzalar).
"""


def gunluge_yaz(metin: str):
    try:
        os.makedirs(VERI_KLASORU, exist_ok=True)
        with open(GUNLUK, "a", encoding="utf-8") as f:
            f.write(time.strftime("%Y-%m-%d %H:%M:%S ") + metin + "\n")
    except OSError:
        pass


def sure_yaz(sn: float) -> str:
    sn = int(sn)
    return f"{sn // 60}:{sn % 60:02d}"


def json_oku(yol, varsayilan):
    try:
        with open(yol, encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError):
        return varsayilan


def json_yaz(yol, veri):
    os.makedirs(os.path.dirname(yol), exist_ok=True)
    with open(yol, "w", encoding="utf-8") as f:
        json.dump(veri, f, ensure_ascii=False, indent=1)


# ---------------------------------------------------------------- düzenlenebilir tablo
class Tablo(ttk.Frame):
    """Çift tıklayarak hücre düzenlenen Treeview + ekle/sil/taşı düğmeleri."""

    def __init__(self, ust, sutunlar: list[tuple[str, str]], genislik: dict | None = None, yukseklik=8):
        super().__init__(ust)
        self.sutunlar = sutunlar
        cer = ttk.Frame(self)
        cer.pack(fill="both", expand=True)
        self.agac = ttk.Treeview(cer, columns=[k for k, _ in sutunlar], show="headings", height=yukseklik)
        for k, ad in sutunlar:
            self.agac.heading(k, text=ad)
            self.agac.column(k, width=(genislik or {}).get(k, 90), anchor="w", stretch=True)
        ys = ttk.Scrollbar(cer, orient="vertical", command=self.agac.yview)
        xs = ttk.Scrollbar(cer, orient="horizontal", command=self.agac.xview)
        self.agac.configure(yscrollcommand=ys.set, xscrollcommand=xs.set)
        self.agac.grid(row=0, column=0, sticky="nsew")
        ys.grid(row=0, column=1, sticky="ns")
        xs.grid(row=1, column=0, sticky="ew")
        cer.rowconfigure(0, weight=1)
        cer.columnconfigure(0, weight=1)
        dg = ttk.Frame(self)
        dg.pack(fill="x", pady=3)
        ttk.Button(dg, text="+ Satır ekle", command=self.ekle).pack(side="left")
        ttk.Button(dg, text="Sil", command=self.sil).pack(side="left", padx=3)
        ttk.Button(dg, text="▲", width=3, command=lambda: self.tasi(-1)).pack(side="left")
        ttk.Button(dg, text="▼", width=3, command=lambda: self.tasi(1)).pack(side="left", padx=3)
        ttk.Label(dg, text="Hücreyi değiştirmek için çift tıklayın.", foreground="#666").pack(side="left", padx=8)
        self.agac.bind("<Double-1>", self._duzenle)
        self._giris = None

    def doldur(self, satirlar: list[dict]):
        self.agac.delete(*self.agac.get_children())
        for s in satirlar:
            self.agac.insert("", "end", values=[s.get(k, "") for k, _ in self.sutunlar])

    def satirlar(self) -> list[dict]:
        return [dict(zip([k for k, _ in self.sutunlar], [str(v) for v in self.agac.item(i, "values")]))
                for i in self.agac.get_children()]

    def ekle(self):
        i = self.agac.insert("", "end", values=[""] * len(self.sutunlar))
        self.agac.selection_set(i)
        self.agac.see(i)

    def sil(self):
        for i in self.agac.selection():
            self.agac.delete(i)

    def tasi(self, yon):
        for i in self.agac.selection():
            self.agac.move(i, "", self.agac.index(i) + yon)

    def _duzenle(self, olay):
        satir = self.agac.identify_row(olay.y)
        sutun = self.agac.identify_column(olay.x)
        if not satir or not sutun:
            return
        n = int(sutun[1:]) - 1
        x, y, w, h = self.agac.bbox(satir, sutun)
        deg = list(self.agac.item(satir, "values"))
        if self._giris:
            self._giris.destroy()
        e = ttk.Entry(self.agac)
        e.insert(0, deg[n] if n < len(deg) else "")
        e.select_range(0, "end")
        e.place(x=x, y=y, width=max(w, 120), height=h)
        e.focus_set()
        self._giris = e

        def kaydet(_=None):
            deg2 = list(self.agac.item(satir, "values"))
            while len(deg2) < len(self.sutunlar):
                deg2.append("")
            deg2[n] = e.get()
            self.agac.item(satir, values=deg2)
            e.destroy()
            self._giris = None

        e.bind("<Return>", kaydet)
        e.bind("<FocusOut>", kaydet)
        e.bind("<Escape>", lambda _: (e.destroy(), setattr(self, "_giris", None)))


# ---------------------------------------------------------------- ana pencere
class Uygulama:
    def __init__(self, kok: tk.Tk, otomatik: list[str] | None = None):
        self.kok = kok
        self.otomatik = otomatik
        self.proje = Proje()
        self.dosyalar: list[dict] = []       # {"yol", "tur", "sayfa", "durum"}
        self.belgeler: dict[str, pdfmetin.Belge] = {}
        self.kuyruk: queue.Queue = queue.Queue()
        self.calisiyor = False
        self.girisler: dict[str, tuple[tk.StringVar, ttk.Label]] = {}
        self.ayar = json_oku(AYAR_DOSYASI, {})
        self.firma = {**VARSAYILAN_FIRMA, **json_oku(FIRMA_DOSYASI, {})}
        kok.title(f"{UYGULAMA} {SURUM} - ASME BPVC VIII-1 2025 Manufacturer's Data Reports")
        kok.geometry("1320x860")
        kok.minsize(1050, 700)
        try:
            kok.iconbitmap(formlar.kaynak_yolu("ikon.ico"))
        except tk.TclError:
            pass
        stil = ttk.Style()
        if "vista" in stil.theme_names():
            stil.theme_use("vista")
        stil.configure("Buyuk.TButton", font=("Segoe UI", 10, "bold"), padding=6)
        self._arayuz()
        self._firma_doldur(kaynak="ayar")
        self.kok.after(100, self._kuyrugu_isle)
        if otomatik:
            self.kok.after(500, self._otomatik_basla)

    # ------------------------------------------------------------ arayüz
    def _arayuz(self):
        ust = ttk.LabelFrame(self.kok, text=" 1. Çizimler ve hesap raporu (PDF) ")
        ust.pack(fill="x", padx=8, pady=(8, 4))
        self.dosya_agac = ttk.Treeview(ust, columns=("ad", "tur", "sayfa", "durum"), show="headings", height=4)
        for k, ad, w in (("ad", "Dosya", 520), ("tur", "Tür", 110), ("sayfa", "Sayfa", 60), ("durum", "Durum", 420)):
            self.dosya_agac.heading(k, text=ad)
            self.dosya_agac.column(k, width=w, anchor="w")
        self.dosya_agac.pack(side="left", fill="x", expand=True, padx=(6, 0), pady=6)
        dg = ttk.Frame(ust)
        dg.pack(side="left", fill="y", padx=6, pady=6)
        ttk.Button(dg, text="+ Çizim PDF", command=lambda: self.dosya_ekle("cizim")).pack(fill="x")
        ttk.Button(dg, text="+ Hesap raporu PDF", command=lambda: self.dosya_ekle("hesap")).pack(fill="x", pady=2)
        ttk.Button(dg, text="Türünü değiştir", command=self.tur_degistir).pack(fill="x")
        ttk.Button(dg, text="Kaldır", command=self.dosya_kaldir).pack(fill="x", pady=2)
        self.oku_dugme = ttk.Button(dg, text="2. Oku ve formu doldur ▶", style="Buyuk.TButton", command=self.oku, width=26)
        self.oku_dugme.pack(fill="x", pady=(6, 0))
        self.ocr_var = tk.BooleanVar(value=self.ayar.get("ocr", True))
        ttk.Checkbutton(dg, text="Çizgiye çevrilmiş yazıları OCR ile oku", variable=self.ocr_var,
                        command=lambda: self.ayar.update(ocr=self.ocr_var.get())).pack(anchor="w", pady=(4, 0))

        il = ttk.Frame(self.kok)
        il.pack(fill="x", padx=8)
        self.ilerleme = ttk.Progressbar(il, mode="determinate", maximum=100)
        self.ilerleme.pack(side="left", fill="x", expand=True)
        self.durum = tk.StringVar(value="Çizim ve hesap PDF'lerini ekleyin, sonra 'Oku ve formu doldur' deyin.")
        ttk.Label(il, textvariable=self.durum, width=80).pack(side="left", padx=8)

        self.defter = ttk.Notebook(self.kok)
        self.defter.pack(fill="both", expand=True, padx=8, pady=4)
        sekmeler: dict[str, ttk.Frame] = {}
        for ad in ("Genel", "Gövde ve dikiş", "Kafalar", "Basınç ve test"):
            sekmeler[ad] = self._kaydirilir_sekme(ad)
        nz = ttk.Frame(self.defter)
        self.defter.add(nz, text="Nozullar (Satır 10)")
        sekmeler["Destek ve notlar"] = self._kaydirilir_sekme("Destek ve notlar")
        sekmeler["Firma"] = self._kaydirilir_sekme("Firma")
        kt = ttk.Frame(self.defter)
        self.defter.add(kt, text="Kontroller (ASME)")
        self.kontrol_sekme = kt
        fa = ttk.Frame(self.defter)
        self.defter.add(fa, text="Form alanları")
        self.form_sekme = fa

        for an, ad, sekme, w3, acik in ALANLAR:
            self._alan(sekmeler[sekme], an, ad, w3, acik)

        # gövde flanşları / kafa flanşları
        cer = ttk.LabelFrame(sekmeler["Gövde ve dikiş"], text=" Gövdedeki gövde flanşları (Body Flanges on Shells, en çok 4) ")
        cer.grid(column=0, columnspan=4, sticky="ew", padx=4, pady=8)
        self.govde_flans = Tablo(cer, FLANS_SUTUNLARI, yukseklik=4)
        self.govde_flans.pack(fill="x")
        cer = ttk.LabelFrame(sekmeler["Kafalar"], text=" Kafalardaki gövde flanşları (Body Flanges on Heads, en çok 2) ")
        cer.grid(column=0, columnspan=4, sticky="ew", padx=4, pady=8)
        self.kafa_flans = Tablo(cer, [("yer", "Yer (a/b)")] + FLANS_SUTUNLARI[1:8] + FLANS_SUTUNLARI[9:], yukseklik=2)
        self.kafa_flans.pack(fill="x")

        # nozullar
        ttk.Label(nz, text="Tüm açıklıklar listelenmeli (W-3 (41)). Aynı bilgili nozullar formda tek satırda "
                           "toplanır; 6 satırı aşanlar U-4'e yazılır. Muayene: Evet = adam deliği / el deliği.",
                  foreground="#444").pack(anchor="w", padx=6, pady=4)
        sut = NOZUL_SUTUNLARI + [("sinif", "Flanş sınıfı"), ("yuzey", "Yüzey"), ("flans_tipi", "Flanş tipi"),
                                 ("muayene", "Muayene"), ("kaynak", "Kaynak")]
        self.nozul_tablo = Tablo(nz, sut, {"isaret": 60, "amac": 110, "adet": 40, "boyut": 80, "tip": 90,
                                           "kalinlik": 75, "ca": 55, "sinif": 70, "yuzey": 50, "muayene": 60,
                                           "kaynak": 260}, yukseklik=20)
        self.nozul_tablo.pack(fill="both", expand=True, padx=6, pady=4)

        # notlar
        dn = sekmeler["Destek ve notlar"]
        r = dn.grid_size()[1]
        ttk.Label(dn, text="Basınç tutan kapaklar ve cıvata/somunları (W-3 (53)) - her satır bir kalem:",
                  font=("Segoe UI", 9, "bold")).grid(row=r, column=0, columnspan=4, sticky="w", padx=4, pady=(12, 2))
        self.kapak_metin = tk.Text(dn, height=4, width=120, font=("Consolas", 9))
        self.kapak_metin.grid(row=r + 1, column=0, columnspan=4, sticky="ew", padx=4)
        ttk.Label(dn, text="Ek açıklamalar (U-4 Remarks) - her satır:  Line 12 | açıklama   "
                           "(otomatik açıklamalar aşağıda, bunlara ek olarak yazılır)",
                  font=("Segoe UI", 9, "bold")).grid(row=r + 2, column=0, columnspan=4, sticky="w", padx=4, pady=(12, 2))
        self.not_metin = tk.Text(dn, height=8, width=120, font=("Consolas", 9))
        self.not_metin.grid(row=r + 3, column=0, columnspan=4, sticky="ew", padx=4)
        ttk.Label(dn, text="Otomatik açıklamalar (çizim/hesaptan; değiştirmek için 'Ek açıklamalar'a yazın, "
                           "istemediğinizi aşağıdan seçip 'Çıkar' deyin):").grid(row=r + 4, column=0, columnspan=4,
                                                                                    sticky="w", padx=4, pady=(12, 2))
        self.oto_liste = tk.Listbox(dn, height=9, width=150, font=("Consolas", 9), selectmode="extended")
        self.oto_liste.grid(row=r + 5, column=0, columnspan=4, sticky="ew", padx=4)
        ttk.Button(dn, text="Seçili otomatik açıklamaları çıkar", command=self.oto_cikar).grid(
            row=r + 6, column=0, sticky="w", padx=4, pady=4)

        fr = sekmeler["Firma"]
        r = fr.grid_size()[1]
        ttk.Button(fr, text="Firma bilgilerini varsayılan olarak kaydet", command=self.firma_kaydet).grid(
            row=r, column=1, sticky="w", pady=10)

        # kontroller
        ust_k = ttk.Frame(kt)
        ust_k.pack(fill="x", padx=6, pady=4)
        ttk.Button(ust_k, text="Kontrolleri yenile", command=self.kontrol_et).pack(side="left")
        self.kontrol_ozet = tk.StringVar()
        ttk.Label(ust_k, textvariable=self.kontrol_ozet, font=("Segoe UI", 9, "bold")).pack(side="left", padx=10)
        self.kontrol_agac = ttk.Treeview(kt, columns=("durum", "madde", "mesaj"), show="headings")
        for k, ad, w in (("durum", "Durum", 70), ("madde", "ASME maddesi", 170), ("mesaj", "Açıklama", 950)):
            self.kontrol_agac.heading(k, text=ad)
            self.kontrol_agac.column(k, width=w, anchor="w", stretch=k == "mesaj")
        self.kontrol_agac.tag_configure("HATA", background="#ffd6d6")
        self.kontrol_agac.tag_configure("UYARI", background="#fff1c9")
        self.kontrol_agac.tag_configure("TAMAM", background="#dcf5dc")
        self.kontrol_agac.pack(fill="both", expand=True, padx=6, pady=4)

        # form alanları
        ust_f = ttk.Frame(fa)
        ust_f.pack(fill="x", padx=6, pady=4)
        ttk.Button(ust_f, text="Yenile", command=self.form_alanlarini_goster).pack(side="left")
        self.yalniz_bos = tk.BooleanVar(value=False)
        ttk.Checkbutton(ust_f, text="Yalnız boş alanlar", variable=self.yalniz_bos,
                        command=self.form_alanlarini_goster).pack(side="left", padx=8)
        ttk.Button(ust_f, text="Seçili elle değerleri sil", command=self.elle_sil).pack(side="left")
        self.form_ozet = tk.StringVar()
        ttk.Label(ust_f, textvariable=self.form_ozet, foreground="#444").pack(side="left", padx=10)
        cer = ttk.Frame(fa)
        cer.pack(fill="both", expand=True, padx=6, pady=(0, 4))
        self.form_agac = ttk.Treeview(cer, columns=("sayfa", "alan", "deger", "elle"), show="headings")
        for k, ad, w in (("sayfa", "Sayfa", 50), ("alan", "Formdaki yeri (madde / sütun [satır])", 520),
                         ("deger", "Otomatik değer", 330), ("elle", "Elle değer (çift tıklayın)", 260)):
            self.form_agac.heading(k, text=ad)
            self.form_agac.column(k, width=w, anchor="w", stretch=k in ("alan", "deger", "elle"))
        self.form_agac.tag_configure("bos", background="#fff1c9")
        self.form_agac.tag_configure("elle", background="#dcf5dc")
        ys = ttk.Scrollbar(cer, orient="vertical", command=self.form_agac.yview)
        self.form_agac.configure(yscrollcommand=ys.set)
        self.form_agac.pack(side="left", fill="both", expand=True)
        ys.pack(side="right", fill="y")
        self.form_agac.bind("<Double-1>", self._elle_duzenle)
        self._form_giris = None
        self.defter.bind("<<NotebookTabChanged>>", self._sekme_degisti)

        # alt: çıktı
        alt = ttk.LabelFrame(self.kok, text=" 3. MDR oluştur ")
        alt.pack(side="bottom", fill="x", padx=8, pady=(0, 8), before=self.defter)   # küçük ekranda da görünsün
        ttk.Label(alt, text="Form:", font=("Segoe UI", 9, "bold")).grid(row=0, column=0, padx=6, pady=(6, 2), sticky="w")
        self.form_adlari = {f"{k}  -  {v[1]}": k for k, v in form_katalog.FORMLAR.items()}
        ilk = self.ayar.get("form", "U-1A")
        ilk = ilk if ilk in form_katalog.FORMLAR else "U-1A"
        self.form_sec = tk.StringVar(value=next(a for a, k in self.form_adlari.items() if k == ilk))
        cb = ttk.Combobox(alt, textvariable=self.form_sec, values=list(self.form_adlari), state="readonly", width=70)
        cb.grid(row=0, column=1, columnspan=2, pady=(6, 2), sticky="ew")
        cb.bind("<<ComboboxSelected>>", lambda _: self._form_degisti())
        ttk.Label(alt, text="Çıktı klasörü:").grid(row=1, column=0, padx=6, pady=2, sticky="w")
        self.cikti_klasor = tk.StringVar(value=self.ayar.get("cikti", ""))
        ttk.Entry(alt, textvariable=self.cikti_klasor, width=70).grid(row=1, column=1, sticky="ew")
        ttk.Button(alt, text="Gözat…", command=self.klasor_sec).grid(row=1, column=2, padx=4)
        self.birlestir = tk.BooleanVar(value=self.ayar.get("birlestir", False))
        self.duzenlenebilir = tk.BooleanVar(value=self.ayar.get("duzenlenebilir", False))
        self.ayirici = tk.StringVar(value=self.ayar.get("ayirici", "."))
        sec = ttk.Frame(alt)
        sec.grid(row=2, column=0, columnspan=3, sticky="w", padx=6)
        ttk.Checkbutton(sec, text="Form ve U-4 tek PDF olsun", variable=self.birlestir).pack(side="left")
        ttk.Checkbutton(sec, text="Form alanları düzenlenebilir kalsın (ş, ğ, ı sadeleşir)",
                        variable=self.duzenlenebilir).pack(side="left", padx=12)
        ttk.Label(sec, text="Ondalık ayırıcı:").pack(side="left", padx=(12, 2))
        ttk.Radiobutton(sec, text="nokta (0.628)", value=".", variable=self.ayirici).pack(side="left")
        ttk.Radiobutton(sec, text="virgül (0,628)", value=",", variable=self.ayirici).pack(side="left")
        dg = ttk.Frame(alt)
        dg.grid(row=3, column=0, columnspan=3, padx=6, pady=(2, 6), sticky="e")
        ttk.Button(dg, text="Projeyi aç…", command=self.proje_ac).pack(side="left")
        ttk.Button(dg, text="Projeyi kaydet…", command=self.proje_kaydet).pack(side="left", padx=4)
        ttk.Button(dg, text="Yardım", command=lambda: messagebox.showinfo("Yardım", YARDIM)).pack(side="left", padx=4)
        self.olustur_dugme = ttk.Button(dg, text=f"MDR PDF oluştur ({self.form()})", style="Buyuk.TButton",
                                        command=self.olustur)
        self.olustur_dugme.pack(side="left", padx=(8, 0))
        alt.columnconfigure(1, weight=1)

    def _kaydirilir_sekme(self, ad) -> ttk.Frame:
        dis = ttk.Frame(self.defter)
        self.defter.add(dis, text=ad)
        tuval = tk.Canvas(dis, highlightthickness=0)
        ys = ttk.Scrollbar(dis, orient="vertical", command=tuval.yview)
        ic = ttk.Frame(tuval)
        ic.bind("<Configure>", lambda e: tuval.configure(scrollregion=tuval.bbox("all")))
        tuval.create_window((0, 0), window=ic, anchor="nw")
        tuval.configure(yscrollcommand=ys.set)
        tuval.pack(side="left", fill="both", expand=True)
        ys.pack(side="right", fill="y")

        def tekerlek(e):
            tuval.yview_scroll(int(-e.delta / 120), "units")
        tuval.bind("<Enter>", lambda _: tuval.bind_all("<MouseWheel>", tekerlek))
        tuval.bind("<Leave>", lambda _: tuval.unbind_all("<MouseWheel>"))
        ic.columnconfigure(1, weight=1)
        return ic

    def _alan(self, cer, an, ad, w3, acik):
        r = cer.grid_size()[1]
        ttk.Label(cer, text=ad).grid(row=r, column=0, sticky="w", padx=(6, 4), pady=1)
        v = tk.StringVar()
        e = ttk.Entry(cer, textvariable=v, width=60)
        e.grid(row=r, column=1, sticky="ew", pady=1)
        ttk.Label(cer, text=w3, foreground="#666", width=6).grid(row=r, column=2, padx=4)
        k = ttk.Label(cer, text="", foreground="#666")
        k.grid(row=r, column=3, sticky="w", padx=4)
        if acik:
            e.bind("<Enter>", lambda _: self.durum.set(f"{ad}: {acik}"))
        e.bind("<KeyRelease>", lambda _, a=an: self._elle(a))
        self.girisler[an] = (v, k)

    def _elle(self, an):
        v, k = self.girisler[an]
        d = self.proje.alanlar[an]
        if v.get() != d.deger:
            k.configure(text="elle", foreground="#0a5")

    # ------------------------------------------------------------ form seçimi ve alanları
    def form(self) -> str:
        return self.form_adlari.get(self.form_sec.get(), "U-1A")

    def _form_degisti(self):
        self.olustur_dugme.configure(text=f"MDR PDF oluştur ({self.form()})")
        self.ayar["form"] = self.form()
        self.durum.set(f"Seçilen form: {self.form_sec.get()}")
        if self.defter.select() == str(self.form_sekme):
            self.form_alanlarini_goster()

    def _sekme_degisti(self, _=None):
        if self.defter.select() == str(self.form_sekme):
            self.form_alanlarini_goster()

    def form_alanlarini_goster(self):
        self._ekrandan_oku()
        kurallar.turet(self.proje)
        form = self.form()
        try:
            p = self.proje.kopya()          # otomatik değerler (elle yazılanlar hariç)
            p.bilgiler.setdefault("elle_alanlar", {}).pop(form, None)
            d = formlar.Doldurucu(p, self.ayirici.get(), form).hazirla()
        except Exception as e:  # noqa: BLE001
            gunluge_yaz("Form önizleme hatası:\n" + traceback.format_exc())
            self.form_ozet.set(f"Hata: {e}")
            return
        elle = self.proje.bilgiler.get("elle_alanlar", {}).get(form, {})
        self.form_agac.delete(*self.form_agac.get_children())
        bos = 0
        alanlar = form_esleme.alan_listesi(form)
        for a in alanlar:
            oto = d.degerler.get(a.ad, "")
            e = elle.get(a.ad, "")
            if not (oto or e.strip()):
                bos += 1
            if self.yalniz_bos.get() and (oto or e.strip()):
                continue
            self.form_agac.insert("", "end", iid=a.ad, values=(a.sayfa + 1, a.aciklama, oto, e),
                                  tags=("elle",) if a.ad in elle else ("bos",) if not oto else ())
        u4 = len(d.u4_satirlari()) if form != "U-4" else 0
        self.form_ozet.set(f"Form {form}: {len(alanlar)} alan, {len(alanlar) - bos} dolu, {bos} boş, "
                           f"{len(elle)} elle" + (f"; U-4'e {u4} satır" if u4 else "") +
                           ". Boş alanlar imza/tarih ya da bu kapta uygulanmayan kısımlar olabilir.")
        self.defter.tab(self.form_sekme, text=f"Form alanları ({form})")

    def _elle_duzenle(self, olay):
        satir = self.form_agac.identify_row(olay.y)
        if not satir:
            return
        x, y, w, h = self.form_agac.bbox(satir, "#4")
        if self._form_giris:
            self._form_giris.destroy()
        deg = self.form_agac.item(satir, "values")
        e = ttk.Entry(self.form_agac)
        e.insert(0, deg[3] or deg[2])
        e.select_range(0, "end")
        e.place(x=x, y=y, width=max(w, 200), height=h)
        e.focus_set()
        self._form_giris = e

        def kaydet(_=None):
            metin = e.get().strip()
            form = self.form()
            elle = self.proje.bilgiler.setdefault("elle_alanlar", {}).setdefault(form, {})
            if metin and metin != deg[2]:
                elle[satir] = metin
            elif not metin and deg[2]:
                elle[satir] = " "        # otomatik değeri boşalt
            else:
                elle.pop(satir, None)
            e.destroy()
            self._form_giris = None
            self.form_alanlarini_goster()
            if self.form_agac.exists(satir):
                self.form_agac.see(satir)
                self.form_agac.selection_set(satir)

        e.bind("<Return>", kaydet)
        e.bind("<FocusOut>", kaydet)
        e.bind("<Escape>", lambda _: (e.destroy(), setattr(self, "_form_giris", None)))

    def elle_sil(self):
        elle = self.proje.bilgiler.setdefault("elle_alanlar", {}).setdefault(self.form(), {})
        for i in self.form_agac.selection():
            elle.pop(i, None)
        self.form_alanlarini_goster()

    # ------------------------------------------------------------ dosyalar
    def dosya_ekle(self, tur):
        yollar = filedialog.askopenfilenames(
            title="Çizim PDF'lerini seçin" if tur == "cizim" else "Hesap raporu PDF'ini seçin",
            filetypes=[("PDF", "*.pdf"), ("Tümü", "*.*")], initialdir=self.ayar.get("son_klasor", ""))
        for y in yollar:
            self._dosya_ekle(y, tur)
        if yollar:
            self.ayar["son_klasor"] = os.path.dirname(yollar[0])
            if not self.cikti_klasor.get():
                self.cikti_klasor.set(os.path.join(os.path.dirname(yollar[0]), "MDR"))

    def _dosya_ekle(self, y, tur):
        if any(d["yol"] == y for d in self.dosyalar):
            return
        self.dosyalar.append({"yol": y, "tur": tur, "sayfa": "", "durum": "bekliyor"})
        self._dosya_listesi()

    def _dosya_listesi(self):
        self.dosya_agac.delete(*self.dosya_agac.get_children())
        for d in self.dosyalar:
            self.dosya_agac.insert("", "end", values=(os.path.basename(d["yol"]),
                                                      "Çizim" if d["tur"] == "cizim" else "Hesap raporu",
                                                      d["sayfa"], d["durum"]))

    def _secili(self):
        ad = [self.dosya_agac.index(i) for i in self.dosya_agac.selection()]
        return ad

    def tur_degistir(self):
        for i in self._secili():
            d = self.dosyalar[i]
            d["tur"] = "hesap" if d["tur"] == "cizim" else "cizim"
            self.belgeler.pop(d["yol"], None)
        self._dosya_listesi()

    def dosya_kaldir(self):
        for i in sorted(self._secili(), reverse=True):
            self.belgeler.pop(self.dosyalar[i]["yol"], None)
            del self.dosyalar[i]
        self._dosya_listesi()

    def klasor_sec(self):
        k = filedialog.askdirectory(title="MDR'lerin kaydedileceği klasör")
        if k:
            self.cikti_klasor.set(k)

    # ------------------------------------------------------------ okuma (arka planda)
    def oku(self):
        if self.calisiyor:
            return
        if not self.dosyalar:
            messagebox.showwarning(UYGULAMA, "Önce çizim ve/veya hesap raporu PDF'i ekleyin.")
            return
        if not any(d["tur"] == "cizim" for d in self.dosyalar):
            if not self.otomatik and not messagebox.askyesno(
                    UYGULAMA, "Çizim eklenmedi. Yalnız hesap raporundan okunsun mu?\n"
                              "(MDR'de çizim bilgisi öncelikli kaynaktır.)"):
                return
        self.calisiyor = True
        self.oku_dugme.configure(state="disabled")
        self.olustur_dugme.configure(state="disabled")
        threading.Thread(target=self._oku_is, args=([dict(d) for d in self.dosyalar],), daemon=True).start()

    def _oku_is(self, dosyalar):
        bas = time.time()
        try:
            toplam = 0
            import pymupdf
            sayfa_sayilari = []
            for d in dosyalar:
                try:
                    with pymupdf.open(d["yol"]) as doc:
                        n = doc.page_count
                except Exception:
                    n = 1
                sayfa_sayilari.append(n)
                toplam += n
            biten = 0
            belgeler = []
            for i, d in enumerate(dosyalar):
                ad = os.path.basename(d["yol"])

                def ilerle(s, n, ek="", ad=ad, onceki=biten):
                    yapilan = onceki + s
                    gecen = time.time() - bas
                    kalan = gecen / yapilan * (toplam - yapilan) if yapilan else 0
                    sayfa = min(toplam, int(yapilan) + (1 if ek else 0))
                    self.kuyruk.put(("ilerleme", yapilan / (toplam + 12) * 100,
                                     f"Okunuyor: sayfa {sayfa} / {toplam} - {ad}" + (f" ({ek})" if ek else "") +
                                     f" - geçen {sure_yaz(gecen)}, kalan ~{sure_yaz(kalan)}"))
                self.kuyruk.put(("dosya", i, "okunuyor…", ""))
                b = pdfmetin.oku(d["yol"], d["tur"], ilerle, ocr_kullan=self.ocr_var.get())
                biten += sayfa_sayilari[i]
                if b.hata:
                    durum = "HATA: " + b.hata
                elif b.ocr_sayfa:
                    durum = f"okundu - {b.ocr_sayfa} sayfa OCR ile ({len(b.satirlar)} satır, {sure_yaz(b.ocr_sure)})"
                elif b.metinsiz_sayfa == b.sayfa_sayisi and b.ocr_hata:
                    durum = "UYARI: yazılar çizgiye çevrilmiş, OCR çalışmadı: " + b.ocr_hata
                elif b.metinsiz_sayfa == b.sayfa_sayisi:
                    durum = "UYARI: metin yok (taranmış PDF?) - CAD'den vektörel PDF alın"
                elif b.metinsiz_sayfa:
                    durum = f"okundu ({b.metinsiz_sayfa} sayfada metin yok)"
                else:
                    durum = f"okundu ({len(b.satirlar)} satır)"
                self.kuyruk.put(("dosya", i, durum, b.sayfa_sayisi))
                belgeler.append(b)

            def adim(i, n, ad):
                self.kuyruk.put(("ilerleme", (toplam + i * 12 / max(n, 1)) / (toplam + 12) * 100,
                                 f"Bilgiler çıkarılıyor ({i}/{n}): {ad}"))
            proje = cikar.cikar(belgeler, Proje(), adim)
            proje.dosyalar = [{"yol": d["yol"], "tur": d["tur"]} for d in dosyalar]
            self.kuyruk.put(("bitti", proje, time.time() - bas))
        except Exception as e:  # noqa: BLE001
            gunluge_yaz("Okuma hatası:\n" + traceback.format_exc())
            self.kuyruk.put(("hata", f"{type(e).__name__}: {e}"))

    def _kuyrugu_isle(self):
        try:
            while True:
                m = self.kuyruk.get_nowait()
                if m[0] == "ilerleme":
                    self.ilerleme["value"] = m[1]
                    self.durum.set(m[2])
                elif m[0] == "dosya":
                    _, i, durum, sayfa = m
                    if i < len(self.dosyalar):
                        self.dosyalar[i]["durum"] = durum
                        if sayfa != "":
                            self.dosyalar[i]["sayfa"] = sayfa
                        self._dosya_listesi()
                elif m[0] == "bitti":
                    self._okuma_bitti(m[1], m[2])
                elif m[0] == "hata":
                    self.calisiyor = False
                    self.oku_dugme.configure(state="normal")
                    self.olustur_dugme.configure(state="normal")
                    self.durum.set("Hata: " + m[1])
                    if not self.otomatik:
                        messagebox.showerror(UYGULAMA, "Okuma sırasında hata:\n" + m[1] + f"\n\nAyrıntı: {GUNLUK}")
                    else:
                        self._otomatik_bitir(False, m[1])
        except queue.Empty:
            pass
        self.kok.after(100, self._kuyrugu_isle)

    def _okuma_bitti(self, proje: Proje, sure):
        self.calisiyor = False
        self.oku_dugme.configure(state="normal")
        self.olustur_dugme.configure(state="normal")
        self.proje = proje
        self._firma_doldur(kaynak="ayar", sadece_bos=True)
        kurallar.turet(self.proje)
        self._ekrana_yaz()
        sonuc = self.kontrol_et()
        self.ilerleme["value"] = 100
        bulunan = sum(1 for a in ALANLAR if self.proje.get(a[0]))
        self.durum.set(f"Tamamlandı ({sure_yaz(sure)}): {bulunan}/{len(ALANLAR)} alan dolu, "
                       f"{len(self.proje.nozullar)} nozul. {sonuc}")
        if self.otomatik:
            self.kok.after(300, self._otomatik_olustur)

    # ------------------------------------------------------------ ekran <-> proje
    def _firma_doldur(self, kaynak="ayar", sadece_bos=False):
        for an in FIRMA_ALANLARI:
            v = self.firma.get(an, "")
            if v and (not sadece_bos or not self.proje.get(an) or self.proje.alanlar[an].kaynak.startswith("kural")):
                self.proje.set(an, v, kaynak)
        self._ekrana_yaz()

    def _ekrana_yaz(self):
        zorunlu = set(kurallar.ZORUNLU)
        for an, (v, k) in self.girisler.items():
            d = self.proje.alanlar[an]
            v.set(d.deger)
            if d.uyari:
                k.configure(text=f"{d.kaynak}  ⚠ {d.uyari}", foreground="#c60")
            elif not d.deger and an in zorunlu:
                k.configure(text="bulunamadı - yazın", foreground="#c00")
            else:
                k.configure(text=d.kaynak, foreground="#666")
        self.nozul_tablo.doldur([{**n.__dict__, "muayene": "Evet" if n.muayene else ""} for n in self.proje.nozullar])
        self.govde_flans.doldur(self.proje.govde_flanslari)
        self.kafa_flans.doldur(self.proje.kafa_flanslari)
        self.kapak_metin.delete("1.0", "end")
        self.kapak_metin.insert("1.0", "\n".join(self.proje.kapaklar))
        self.not_metin.delete("1.0", "end")
        self.not_metin.insert("1.0", "\n".join(f"{m} | {t}" for m, t in self.proje.notlar))
        self._oto_liste_yenile()

    def _oto_liste_yenile(self):
        self.oto_liste.delete(0, "end")
        for m, t in kurallar.otomatik_notlar(self.proje):
            self.oto_liste.insert("end", f"{m:8} {t}")

    def oto_cikar(self):
        secili = [self.oto_liste.get(i)[9:] for i in self.oto_liste.curselection()]
        if not secili:
            return
        self._ekrandan_oku()
        self.proje.kapaklar = [k for k in self.proje.kapaklar if k not in secili]
        self.proje.bilgiler["hesap_notlari"] = [t for t in self.proje.bilgiler.get("hesap_notlari", []) if t not in secili]
        cikarilan = self.proje.bilgiler.setdefault("cikarilan_notlar", [])
        cikarilan += secili
        self._ekrana_yaz()

    def _ekrandan_oku(self):
        for an, (v, k) in self.girisler.items():
            d = self.proje.alanlar[an]
            yeni = v.get().strip()
            if yeni != d.deger:
                d.deger, d.kaynak, d.uyari = yeni, "elle", ""
        nozullar = []
        for s in self.nozul_tablo.satirlar():
            if not any(s.get(k) for k, _ in NOZUL_SUTUNLARI):
                continue
            mu = s.get("muayene", "").strip().lower() in ("evet", "yes", "e", "x", "1", "true")
            nozullar.append(Nozul(**{k: s.get(k, "") for k in Nozul.__dataclass_fields__ if k != "muayene"}, muayene=mu))
        self.proje.nozullar = nozullar
        self.proje.govde_flanslari = [s for s in self.govde_flans.satirlar() if any(s.values())]
        self.proje.kafa_flanslari = [s for s in self.kafa_flans.satirlar() if any(s.values())]
        self.proje.kapaklar = [x.strip() for x in self.kapak_metin.get("1.0", "end").splitlines() if x.strip()]
        notlar = []
        for x in self.not_metin.get("1.0", "end").splitlines():
            if not x.strip():
                continue
            if "|" in x:
                m, t = x.split("|", 1)
                notlar.append([m.strip(), t.strip()])
            else:
                notlar.append(["Line 12", x.strip()])
        self.proje.notlar = notlar

    def kontrol_et(self) -> str:
        self._ekrandan_oku()
        sonuc = kurallar.kontroller(self.proje)
        self.kontrol_agac.delete(*self.kontrol_agac.get_children())
        sira = {"HATA": 0, "UYARI": 1, "TAMAM": 2}
        for d, m, t in sorted(sonuc, key=lambda x: sira[x[0]]):
            self.kontrol_agac.insert("", "end", values=(d, m, t), tags=(d,))
        h = sum(1 for d, _, _ in sonuc if d == "HATA")
        u = sum(1 for d, _, _ in sonuc if d == "UYARI")
        ozet = f"{h} hata, {u} uyarı"
        self.kontrol_ozet.set(ozet + ("  - MDR'yi oluşturmadan önce hataları giderin." if h else ""))
        self.defter.tab(self.kontrol_sekme, text=f"Kontroller (ASME) - {h} hata, {u} uyarı")
        self._oto_liste_yenile()
        return f"Kontrol: {ozet}."

    def firma_kaydet(self):
        self._ekrandan_oku()
        self.firma = {an: self.proje.get(an) for an in FIRMA_ALANLARI}
        json_yaz(FIRMA_DOSYASI, self.firma)
        for an in FIRMA_ALANLARI:
            self.proje.alanlar[an].kaynak = "ayar"
        self._ekrana_yaz()
        messagebox.showinfo(UYGULAMA, "Firma bilgileri kaydedildi; yeni projelerde otomatik gelecek.")

    # ------------------------------------------------------------ proje dosyası
    def proje_kaydet(self):
        self._ekrandan_oku()
        y = filedialog.asksaveasfilename(defaultextension=".mdr.json",
                                         initialfile=f"{self.proje.get('seri_no') or 'proje'}.mdr.json",
                                         filetypes=[("MDR projesi", "*.mdr.json"), ("JSON", "*.json")])
        if y:
            self.proje.dosyalar = [{"yol": d["yol"], "tur": d["tur"]} for d in self.dosyalar]
            with open(y, "w", encoding="utf-8") as f:
                f.write(self.proje.json())
            self.durum.set(f"Proje kaydedildi: {y}")

    def proje_ac(self):
        y = filedialog.askopenfilename(filetypes=[("MDR projesi", "*.mdr.json *.json")])
        if not y:
            return
        try:
            with open(y, encoding="utf-8") as f:
                self.proje = Proje.jsondan(f.read())
        except (OSError, ValueError, TypeError) as e:
            messagebox.showerror(UYGULAMA, f"Proje açılamadı: {e}")
            return
        self.dosyalar = [{**d, "sayfa": "", "durum": "projeden"} for d in self.proje.dosyalar]
        self._dosya_listesi()
        self._ekrana_yaz()
        self.kontrol_et()
        self.durum.set(f"Proje açıldı: {y}")

    # ------------------------------------------------------------ MDR oluştur
    def olustur(self):
        if self.calisiyor:
            return
        self._ekrandan_oku()
        kurallar.turet(self.proje)
        self._ekrana_yaz()
        self.kontrol_et()
        h = sum(1 for d, _, _ in kurallar.kontroller(self.proje) if d == "HATA")
        if h and not self.otomatik and not messagebox.askyesno(
                UYGULAMA, f"Kontrollerde {h} hata var (Kontroller sekmesine bakın).\nYine de MDR oluşturulsun mu?"):
            self.defter.select(self.kontrol_sekme)
            return
        klasor = self.cikti_klasor.get().strip()
        if not klasor:
            klasor = filedialog.askdirectory(title="MDR'lerin kaydedileceği klasör")
            if not klasor:
                return
            self.cikti_klasor.set(klasor)
        self.ayar.update(cikti=klasor, birlestir=self.birlestir.get(), duzenlenebilir=self.duzenlenebilir.get(),
                         ayirici=self.ayirici.get(), form=self.form())
        json_yaz(AYAR_DOSYASI, self.ayar)
        self.ilerleme["value"] = 20
        self.durum.set(f"Form {self.form()} dolduruluyor…")
        self.kok.update_idletasks()
        try:
            d = formlar.Doldurucu(self.proje, self.ayirici.get(), self.form())
            self.ilerleme["value"] = 50
            dosyalar = d.yaz(klasor, self.duzenlenebilir.get(), self.birlestir.get())
        except Exception as e:  # noqa: BLE001
            gunluge_yaz("Oluşturma hatası:\n" + traceback.format_exc())
            self.durum.set(f"Hata: {e}")
            if self.otomatik:
                self._otomatik_bitir(False, str(e))
            else:
                messagebox.showerror(UYGULAMA, f"MDR oluşturulamadı:\n{e}\n\nAyrıntı: {GUNLUK}")
            return
        self.ilerleme["value"] = 100
        u4 = len(d.u4_satirlari())
        self.durum.set(f"Oluşturuldu: {', '.join(os.path.basename(x) for x in dosyalar)} (U-4'te {u4} satır). "
                       f"Boş kalan alanları 'Form alanları' sekmesinden kontrol edin.")
        gunluge_yaz("Oluşturuldu: " + ", ".join(dosyalar))
        if self.otomatik:
            self._otomatik_bitir(True, "", dosyalar)
            return
        if messagebox.askyesno(UYGULAMA, "MDR oluşturuldu:\n\n" + "\n".join(dosyalar) + "\n\nKlasör açılsın mı?"):
            klasoru_ac(klasor)

    # ------------------------------------------------------------ otomatik (CI testi)
    def _otomatik_basla(self):
        cizimler, hesaplar, cikti = self.otomatik[:3]
        if len(self.otomatik) > 4 and self.otomatik[4] in form_katalog.FORMLAR:
            self.form_sec.set(next(a for a, k in self.form_adlari.items() if k == self.otomatik[4]))
            self._form_degisti()
        for y in [x for x in cizimler.split(";") if x]:
            self._dosya_ekle(y, "cizim")
        for y in [x for x in hesaplar.split(";") if x]:
            self._dosya_ekle(y, "hesap")
        self.cikti_klasor.set(cikti)
        self.oku()

    def _otomatik_olustur(self):
        self.olustur()

    def _otomatik_bitir(self, basarili, hata="", dosyalar=None):
        sonuc = {"basarili": basarili, "hata": hata, "dosyalar": dosyalar or [],
                 "alanlar": {k: v.deger for k, v in self.proje.alanlar.items()},
                 "nozul_sayisi": len(self.proje.nozullar),
                 "kontroller": kurallar.kontroller(self.proje), "durum": self.durum.get()}
        json_yaz(self.otomatik[3], sonuc)
        self.kok.after(200, self.kok.destroy)


def klasoru_ac(k):
    try:
        if sys.platform == "win32":
            os.startfile(k)  # noqa: S606
        elif sys.platform == "darwin":
            subprocess.Popen(["open", k])
        else:
            subprocess.Popen(["xdg-open", k])
    except OSError:
        pass


def oztest(klasor: str, cikti: str) -> int:
    """Pencere açmadan örnek dosyalarla uçtan uca deneme (CI için)."""
    import glob
    satirlar = []
    try:
        cizim = sorted(glob.glob(os.path.join(klasor, "DHB*.pdf")))
        hesap = sorted(glob.glob(os.path.join(klasor, "*Hesap*.pdf")))
        bel = [pdfmetin.oku(y, "cizim") for y in cizim] + [pdfmetin.oku(y, "hesap") for y in hesap]
        p = cikar.cikar(bel)
        for k, v in {"imalatci": "TEST FIRMA", "imalatci_adres": "Adres", "yetki_no": "1", "yetki_bitis": "2027",
                     "firma_kisa": "TEST", "imal_yeri": "Kocaeli", "ai_firma": "AI", "ai_firma_yer": "MA"}.items():
            p.set(k, v, "ayar")
        kurallar.turet(p)
        d = formlar.Doldurucu(p)
        dosyalar = d.yaz(os.path.join(os.path.dirname(os.path.abspath(cikti)), "oztest_cikti"))
        beklenen = {"mawp_ic": "0.628 MPa", "test_basinc": "0.988 MPa", "kabuk_malzeme": "SA-516 Gr. 70",
                    "seri_no": "4671-01-01", "boy_dikis": "Type 1", "kafa_a_min": "8 mm", "mdmt": "-18 °C"}
        hata = 0
        for k, v in beklenen.items():
            ok = p.get(k) == v
            hata += not ok
            satirlar.append(f"{'TAMAM' if ok else 'HATA '} {k}: {p.get(k)!r} (beklenen {v!r})")
        ok = len(p.nozullar) == 13
        hata += not ok
        satirlar.append(f"{'TAMAM' if ok else 'HATA '} nozul sayısı {len(p.nozullar)} (beklenen 13)")
        import pymupdf
        metin = ""
        for x in dosyalar:
            with pymupdf.open(x) as doc:
                metin += "".join(pg.get_text() for pg in doc)
        for aranan in ("SA-516 Gr. 70", "0.628 MPa", "NPS 2 (DN 50)", "UW-16.1(d)", "(07/25)", "Line 12"):
            ok = aranan in metin
            hata += not ok
            satirlar.append(f"{'TAMAM' if ok else 'HATA '} PDF'te '{aranan}'")
        satirlar.append("Dosyalar: " + ", ".join(dosyalar))
        # Appendix W'deki tüm formlar (exe içindeki şablonlar dahil)
        for f in form_katalog.FORMLAR:
            try:
                ys = formlar.Doldurucu(p, ".", f).yaz(os.path.join(os.path.dirname(os.path.abspath(cikti)),
                                                                  "oztest_formlar", f))
                with pymupdf.open(ys[0]) as doc:
                    ok = "4671-01-01" in "".join(pg.get_text() for pg in doc) and doc.page_count == \
                        form_katalog.katalog(f).sayfa_sayisi
            except Exception as e:  # noqa: BLE001
                ok, ys = False, [repr(e)]
            hata += not ok
            satirlar.append(f"{'TAMAM' if ok else 'HATA '} Form {f}: {', '.join(os.path.basename(x) for x in ys)}")
        # OCR motoru (exe içindeki modeller dahil): yazılı bir sayfayı resme çevirip oku
        hata += not _ocr_dene(satirlar)
        kod = 1 if hata else 0
    except Exception:  # noqa: BLE001
        satirlar.append(traceback.format_exc())
        kod = 2
    with open(cikti, "w", encoding="utf-8") as f:
        f.write("\n".join(satirlar) + "\n")
    return kod


def _ocr_dene(satirlar: list[str]) -> bool:
    import numpy as np
    import pymupdf
    import ocr
    t0 = time.time()
    if not ocr.kullanilabilir():
        satirlar.append("HATA  OCR: " + ocr.hata())
        return False
    doc = pymupdf.open()
    pg = doc.new_page(width=420, height=90)
    pg.insert_text((20, 50), "DESIGN PRESSURE 0.628 MPa", fontsize=22)
    pix = pg.get_pixmap(dpi=200, colorspace=pymupdf.csGRAY)
    img = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.h, pix.w)
    metin = " ".join(t for _, t, _ in ocr._oku_resim(ocr._yukle(), img))
    ok = "0.628" in metin and "PRESSURE" in metin.upper().replace(" ", "")
    satirlar.append(f"{'TAMAM' if ok else 'HATA '} OCR: {metin!r} ({time.time() - t0:.1f} s)")
    return ok


def main():
    arg = sys.argv[1:]
    if arg[:1] == ["--oztest"]:
        sys.exit(oztest(arg[1], arg[2]))
    otomatik = arg[1:6] if arg[:1] == ["--otomatik"] and len(arg) >= 5 else None
    kok = tk.Tk()
    try:
        Uygulama(kok, otomatik)
    except Exception:  # noqa: BLE001
        gunluge_yaz("Başlatma hatası:\n" + traceback.format_exc())
        raise
    kok.mainloop()


if __name__ == "__main__":
    main()
