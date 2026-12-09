"""PDF İsimlendirici - bir klasördeki PDF'leri içeriklerine göre, sizin yazdığınız kurallarla
yeni adlarla başka bir klasöre kopyalar. Orijinal dosyalara dokunulmaz."""
from __future__ import annotations

import csv
import json
import os
import queue
import shutil
import sys
import threading
import time
import traceback
import tkinter as tk
from tkinter import filedialog, messagebox, simpledialog, ttk

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import motor  # noqa: E402

UYGULAMA = "PDF İsimlendirici"
SURUM = "1.0"
VERI_KLASORU = os.path.join(os.environ.get("APPDATA") or os.path.expanduser("~"), "PdfIsimlendirici")
AYAR_DOSYASI = os.path.join(VERI_KLASORU, "ayarlar.json")
GUNLUK = os.path.join(VERI_KLASORU, "gunluk.txt")
RAPOR_ADI = "_isimlendirme_raporu.csv"

ORNEK_PROFILLER = {
    "Örnek: Fatura no + tarih": "{etiket:Fatura No}_{tarih:Fatura Tarihi|bicim:YYYY-AA-GG}",
    "Örnek: Belge türüne göre": (
        "# Yukarıdan aşağı denenir; koşulu uyan İLK satır kullanılır.\n"
        "irsaliye => İrsaliye_{etiket:İrsaliye No}_{tarih|bicim:YYYY-AA-GG}\n"
        "fatura + !iade => Fatura_{efatura}_{arasi:Sayın..Adres|kelime:1-2}\n"
        "# Koşulsuz son satır: hiçbiri uymazsa bu kullanılır\n"
        "Diger_{sira:3}_{eskiad}"),
    "Örnek: Firma adı + tarih": "{satir:1|kelime:1-2}_{tarih|bicim:YYYY-AA-GG}",
}

YARDIM = """KURAL NASIL YAZILIR?

Her satır bir kuraldır:      KOŞUL => ŞABLON
Koşul yazmazsanız o satır her belgeye uyar. Satırlar yukarıdan aşağı denenir,
koşulu uyan İLK satırın şablonu kullanılır. # ile başlayan satırlar yorumdur.

KOŞUL
  fatura                   metinde "fatura" geçiyorsa
  fatura + 2024            ikisi de geçiyorsa
  fatura + !iade           "fatura" geçiyor, "iade" geçmiyorsa
  (Büyük/küçük harf ve ş/s, ı/i gibi farklar önemsenmez.)

ŞABLON: düz yazı ve { } içinde alanlar. Örnek:
  Fatura_{etiket:Fatura No}_{tarih:Fatura Tarihi|bicim:YYYY-AA-GG}

ALANLAR
  {etiket:Fatura No}      "Fatura No" yazısından sonra gelen değer (aynı satır; boşsa alt satır)
  {arasi:Sayın..Adres}    iki ifade arasındaki metin
  {satir:1}               1. dolu satır   ({satir:-1} son satır)
  {tarih}                 belgedeki ilk tarih
  {tarih:Fatura Tarihi}   "Fatura Tarihi" yazısından sonraki ilk tarih
  {vkn} {tckn} {iban} {efatura} {eposta} {telefon} {plaka} {sayi} {tutar}
                          hazır desenler; hepsi etiketle de kullanılabilir: {tutar:Genel Toplam}
  {desen:...}             düzenli ifade (regex); parantez içi grup alınır: {desen:No\\s*(\\d+)}
  {eskiad}                dosyanın eski adı (uzantısız)
  {sira} {sira:3}         sıra numarası (3 haneli: 001, 002 ...)
  {sayfa}                 PDF'in sayfa sayısı
  {bugun} {bugun:GG.AA.YYYY}  bugünün tarihi

DEĞİŞTİRİCİLER  (alanın sonuna | ile eklenir, birden fazla olabilir)
  |kelime:1     ilk kelime      |kelime:1-3  ilk üç kelime
  |ilk:20       ilk 20 harf     |son:4       son 4 harf
  |buyuk  |kucuk  |baslik       harf düzeni
  |ascii        Türkçe harfleri sadeleştir (ş→s, ğ→g ...)
  |bosluk:_     boşlukları _ yap
  |rakam        yalnız rakamlar
  |sil:Ltd,Şti  bu ifadeleri çıkar
  |bicim:YYYY-AA-GG   tarihi biçimle (GG gün, AA ay, AY ay adı, YYYY/YY yıl)
  |kacinci:2    2. eşleşmeyi al
  |varsayilan:YOK   bulunamazsa bu yazılsın (yoksa dosya "eksik" sayılır)

İPUÇLARI
  * Önce "Seçili PDF'in metni" ile belgenin programın gördüğü metnine bakın;
    oradan bir yazıyı seçip "Etiket olarak ekle" diyebilirsiniz.
  * Kuralı değiştirip tekrar "Önizle" deyin: metinler bir kez okunur, ikinci önizleme anında biter.
  * Yeni adı elle değiştirmek için listede satıra çift tıklayın. ✓ sütununa tıklayıp dosyayı hariç tutabilirsiniz.
  * Aynı ada düşen dosyalar _2, _3 ile ayrılır. Orijinal dosyalar değişmez; adlandırılmış kopyalar
    seçtiğiniz klasöre konur ve oraya bir rapor (CSV) yazılır.
  * Taranmış (resim) PDF'ler Windows'un yerleşik yazı tanıma (OCR) özelliğiyle okunur.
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
    return f"{sn // 3600}:{sn % 3600 // 60:02d}:{sn % 60:02d}" if sn >= 3600 else f"{sn // 60}:{sn % 60:02d}"


class Satir:
    def __init__(self, yol: str, goreli: str):
        self.yol = yol
        self.goreli = goreli
        self.taban: str | None = None   # üretilen (veya elle yazılan) ad, uzantısız
        self.yeni: str | None = None    # benzersizleştirilmiş son ad, uzantısız
        self.kural = ""
        self.durum = ""
        self.tur = "bekliyor"           # ok / eksik / hata / uymadi / elle
        self.sec = True
        self.ocr = 0


class Uygulama:
    def __init__(self, kok: tk.Tk, otomatik: list[str] | None = None):
        self.kok = kok
        self.otomatik = otomatik
        self.otomatik_hatalar: list[str] = []
        self.kuyruk: queue.Queue = queue.Queue()
        self.durdur = threading.Event()
        self.calisiyor = False
        self.satirlar: list[Satir] = []
        self.onbellek: dict[tuple, tuple[str, int, int]] = {}
        self.ayar = self._ayar_oku()
        self.profiller: dict[str, str] = {**ORNEK_PROFILLER, **self.ayar.get("profiller", {})}

        kok.title(f"{UYGULAMA} {SURUM}")
        kok.geometry(self.ayar.get("boyut", "1100x760"))
        kok.minsize(900, 600)
        kok.protocol("WM_DELETE_WINDOW", self.kapat)
        self._arayuz()
        kok.after(100, self._kuyruk_isle)
        if otomatik:
            kok.after(500, self._otomatik_basla)

    # ------------------------------------------------------------------ arayüz
    def _arayuz(self):
        k = self.kok
        stil = ttk.Style()
        if "vista" in stil.theme_names():
            stil.theme_use("vista")
        stil.configure("Buyuk.TButton", padding=(10, 5))
        ana = ttk.Frame(k, padding=8)
        ana.pack(fill="both", expand=True)

        # Klasörler
        kf = ttk.Frame(ana)
        kf.pack(fill="x")
        kf.columnconfigure(1, weight=1)
        self.v_klasor = tk.StringVar(value=self.ayar.get("klasor", ""))
        self.v_cikti = tk.StringVar(value=self.ayar.get("cikti", ""))
        self.v_alt = tk.BooleanVar(value=self.ayar.get("alt", False))
        ttk.Label(kf, text="PDF klasörü:").grid(row=0, column=0, sticky="w", pady=2)
        ttk.Entry(kf, textvariable=self.v_klasor).grid(row=0, column=1, sticky="ew", padx=4)
        ttk.Button(kf, text="Seç…", command=self.klasor_sec).grid(row=0, column=2)
        ttk.Checkbutton(kf, text="Alt klasörler de", variable=self.v_alt).grid(row=0, column=3, padx=(8, 0))
        ttk.Label(kf, text="Kopyaların konacağı klasör:").grid(row=1, column=0, sticky="w", pady=2)
        ttk.Entry(kf, textvariable=self.v_cikti).grid(row=1, column=1, sticky="ew", padx=4)
        ttk.Button(kf, text="Seç…", command=self.cikti_sec).grid(row=1, column=2)

        # Kurallar
        rf = ttk.LabelFrame(ana, text=" İsimlendirme şartı (her satır bir kural:  koşul => şablon) ", padding=6)
        rf.pack(fill="x", pady=(8, 4))
        rf.columnconfigure(0, weight=1)
        self.t_kural = tk.Text(rf, height=7, font=("Consolas", 11), undo=True, wrap="none")
        self.t_kural.grid(row=0, column=0, rowspan=5, sticky="nsew")
        sb = ttk.Scrollbar(rf, orient="vertical", command=self.t_kural.yview)
        sb.grid(row=0, column=1, rowspan=5, sticky="ns")
        self.t_kural.configure(yscrollcommand=sb.set)
        self.t_kural.insert("1.0", self.ayar.get("kurallar", ORNEK_PROFILLER["Örnek: Fatura no + tarih"]))
        self.t_kural.edit_reset()

        sag = ttk.Frame(rf)
        sag.grid(row=0, column=2, rowspan=5, sticky="n", padx=(8, 0))
        ttk.Label(sag, text="Kayıtlı şartlar:").pack(anchor="w")
        self.v_profil = tk.StringVar()
        self.c_profil = ttk.Combobox(sag, textvariable=self.v_profil, width=30, state="readonly",
                                     values=list(self.profiller))
        self.c_profil.pack(fill="x")
        self.c_profil.bind("<<ComboboxSelected>>", lambda e: self.profil_yukle())
        bf = ttk.Frame(sag)
        bf.pack(fill="x", pady=2)
        ttk.Button(bf, text="Kaydet…", command=self.profil_kaydet).pack(side="left", expand=True, fill="x")
        ttk.Button(bf, text="Sil", command=self.profil_sil).pack(side="left", expand=True, fill="x")
        self.mb_alan = ttk.Menubutton(sag, text="➕ Alan / koşul ekle")
        self.mb_alan.pack(fill="x", pady=(6, 2))
        self.mb_alan["menu"] = self._alan_menusu(self.mb_alan)
        ttk.Button(sag, text="❓ Nasıl yazılır?", command=self.yardim).pack(fill="x")

        # Seçenekler
        of = ttk.Frame(ana)
        of.pack(fill="x", pady=4)
        self.v_sayfa = tk.IntVar(value=self.ayar.get("sayfa", 3))
        self.v_ocr = tk.BooleanVar(value=self.ayar.get("ocr", True))
        self.v_eksik = tk.BooleanVar(value=self.ayar.get("eksik_atla", True))
        ttk.Label(of, text="Her PDF'in ilk").pack(side="left")
        ttk.Spinbox(of, from_=0, to=999, width=4, textvariable=self.v_sayfa).pack(side="left", padx=3)
        ttk.Label(of, text="sayfası okunsun (0 = tümü)").pack(side="left")
        ttk.Checkbutton(of, text="Taranmış PDF'leri OCR ile oku", variable=self.v_ocr).pack(side="left", padx=16)
        ttk.Checkbutton(of, text="Bulunamayan alanı olan dosyaları kopyalama", variable=self.v_eksik,
                        command=self._eksik_degisti).pack(side="left")

        # Düğmeler
        df = ttk.Frame(ana)
        df.pack(fill="x", pady=4)
        self.b_onizle = ttk.Button(df, text="🔍  Önizle", style="Buyuk.TButton", command=self.onizle)
        self.b_onizle.pack(side="left")
        self.b_kopyala = ttk.Button(df, text="📁  Kopyala ve adlandır", style="Buyuk.TButton",
                                    command=self.kopyala, state="disabled")
        self.b_kopyala.pack(side="left", padx=6)
        self.b_metin = ttk.Button(df, text="📄  Seçili PDF'in metni", style="Buyuk.TButton", command=self.metin_goster)
        self.b_metin.pack(side="left")
        self.b_durdur = ttk.Button(df, text="⏹  Durdur", style="Buyuk.TButton", command=self.durdur.set,
                                   state="disabled")
        self.b_durdur.pack(side="left", padx=6)
        self.l_ozet = ttk.Label(df, text="")
        self.l_ozet.pack(side="right")

        # Liste
        lf = ttk.Frame(ana)
        lf.pack(fill="both", expand=True)
        kolonlar = ("sec", "no", "eski", "yeni", "kural", "durum")
        self.agac = ttk.Treeview(lf, columns=kolonlar, show="headings", selectmode="browse")
        for c, baslik, gen, uz in (("sec", "✓", 30, False), ("no", "#", 45, False), ("eski", "Eski ad", 260, True),
                                   ("yeni", "Yeni ad", 330, True), ("kural", "Kural", 150, True),
                                   ("durum", "Durum", 220, True)):
            self.agac.heading(c, text=baslik)
            self.agac.column(c, width=gen, stretch=uz, anchor="center" if c in ("sec", "no") else "w")
        ys = ttk.Scrollbar(lf, orient="vertical", command=self.agac.yview)
        xs = ttk.Scrollbar(lf, orient="horizontal", command=self.agac.xview)
        self.agac.configure(yscrollcommand=ys.set, xscrollcommand=xs.set)
        self.agac.grid(row=0, column=0, sticky="nsew")
        ys.grid(row=0, column=1, sticky="ns")
        xs.grid(row=1, column=0, sticky="ew")
        lf.rowconfigure(0, weight=1)
        lf.columnconfigure(0, weight=1)
        for tur, renk in (("ok", "#e8f6e8"), ("elle", "#e6efff"), ("eksik", "#fff4d6"), ("hata", "#fde2e2"),
                          ("uymadi", "#eeeeee"), ("bekliyor", "#ffffff")):
            self.agac.tag_configure(tur, background=renk)
        self.agac.tag_configure("haric", foreground="#999999")
        self.agac.bind("<Button-1>", self._agac_tik)
        self.agac.bind("<Double-1>", self._agac_cift)
        self.agac.bind("<space>", lambda e: self._sec_degistir(self.agac.focus()))

        # İlerleme
        pf = ttk.Frame(ana)
        pf.pack(fill="x", pady=(6, 0))
        self.p_bar = ttk.Progressbar(pf, mode="determinate")
        self.p_bar.pack(fill="x")
        self.l_durum = ttk.Label(pf, text="Hazır. Bir klasör seçip kuralınızı yazın, sonra Önizle'ye basın.")
        self.l_durum.pack(anchor="w", pady=(2, 0))

    def _alan_menusu(self, ust):
        m = tk.Menu(ust, tearoff=False)

        def sor(baslik, soru, sablon, ornek=""):
            def f():
                d = simpledialog.askstring(baslik, soru, initialvalue=ornek, parent=self.kok)
                if d:
                    self._ekle(sablon.format(d.strip()))
            return f

        def arasi():
            a = simpledialog.askstring("İki ifade arası", "Başlangıç ifadesi (ör. Sayın):", parent=self.kok)
            if not a:
                return
            b = simpledialog.askstring("İki ifade arası", "Bitiş ifadesi (ör. Adres):", parent=self.kok)
            if b:
                self._ekle("{arasi:" + a.strip() + ".." + b.strip() + "}")

        m.add_command(label="Etiketten sonraki değer…   {etiket:…}",
                      command=sor("Etiket", "Hangi yazıdan sonraki değer alınsın? (ör. Fatura No)", "{{etiket:{}}}"))
        m.add_command(label="İki ifade arasındaki metin…   {arasi:…}", command=arasi)
        m.add_command(label="N. satır…   {satir:N}", command=sor("Satır", "Kaçıncı satır? (son satır için -1)",
                                                              "{{satir:{}}}", "1"))
        m.add_separator()
        m.add_command(label="Tarih (ilk tarih)   {tarih}", command=lambda: self._ekle("{tarih|bicim:YYYY-AA-GG}"))
        m.add_command(label="Etiketten sonraki tarih…", command=sor(
            "Tarih", "Hangi yazıdan sonraki tarih? (ör. Fatura Tarihi)", "{{tarih:{}|bicim:YYYY-AA-GG}}"))
        alt = tk.Menu(m, tearoff=False)
        for ad, acik in motor.HAZIR_ACIKLAMA.items():
            if ad != "tarih":
                alt.add_command(label=f"{acik}   {{{ad}}}", command=lambda a=ad: self._ekle("{" + a + "}"))
        alt.add_separator()
        alt.add_command(label="Etiketten sonraki tutar…", command=sor(
            "Tutar", "Hangi yazıdan sonraki tutar? (ör. Genel Toplam)", "{{tutar:{}}}"))
        m.add_cascade(label="Hazır desenler (VKN, TCKN, IBAN, e-Fatura…)", menu=alt)
        m.add_command(label="Kendi deseniniz (regex)…", command=sor(
            "Desen", "Düzenli ifade (parantez içindeki kısım alınır):", "{{desen:{}}}", r"No\s*(\d+)"))
        m.add_separator()
        m.add_command(label="Sıra numarası   {sira:3}", command=lambda: self._ekle("{sira:3}"))
        m.add_command(label="Eski dosya adı   {eskiad}", command=lambda: self._ekle("{eskiad}"))
        m.add_command(label="Sayfa sayısı   {sayfa}", command=lambda: self._ekle("{sayfa}"))
        m.add_command(label="Bugünün tarihi   {bugun}", command=lambda: self._ekle("{bugun:YYYY-AA-GG}"))
        m.add_separator()
        m.add_command(label="Bu satıra koşul ekle (metinde geçiyorsa)…", command=self._kosul_ekle)
        return m

    def _ekle(self, metin: str):
        self.t_kural.insert("insert", metin)
        self.t_kural.focus_set()

    def _kosul_ekle(self):
        d = simpledialog.askstring("Koşul", "Bu kural hangi metni içeren PDF'lere uygulansın?\n"
                                   "(ör. irsaliye   ya da   fatura + !iade)", parent=self.kok)
        if not d:
            return
        bas = self.t_kural.index("insert linestart")
        son = self.t_kural.index("insert lineend")
        satir = self.t_kural.get(bas, son)
        if "=>" in satir:
            satir = satir.split("=>", 1)[1].strip()
        self.t_kural.delete(bas, son)
        self.t_kural.insert(bas, f"{d.strip()} => {satir}")

    def yardim(self):
        p = tk.Toplevel(self.kok)
        p.title("Kural nasıl yazılır?")
        p.geometry("820x640")
        t = tk.Text(p, wrap="word", font=("Consolas", 10), padx=10, pady=10)
        s = ttk.Scrollbar(p, command=t.yview)
        t.configure(yscrollcommand=s.set)
        s.pack(side="right", fill="y")
        t.pack(fill="both", expand=True)
        t.insert("1.0", YARDIM)
        t.configure(state="disabled")

    # ------------------------------------------------------------------ profiller / ayarlar
    def _ayar_oku(self) -> dict:
        try:
            with open(AYAR_DOSYASI, encoding="utf-8") as f:
                return json.load(f)
        except (OSError, ValueError):
            return {}

    def _ayar_yaz(self):
        try:
            os.makedirs(VERI_KLASORU, exist_ok=True)
            kullanici = {a: m for a, m in self.profiller.items() if ORNEK_PROFILLER.get(a) != m}
            veri = {"klasor": self.v_klasor.get(), "cikti": self.v_cikti.get(), "alt": self.v_alt.get(),
                    "kurallar": self.t_kural.get("1.0", "end-1c"), "sayfa": self._sayfa(),
                    "ocr": self.v_ocr.get(), "eksik_atla": self.v_eksik.get(), "profiller": kullanici,
                    "boyut": self.kok.geometry()}
            with open(AYAR_DOSYASI, "w", encoding="utf-8") as f:
                json.dump(veri, f, ensure_ascii=False, indent=1)
        except OSError as e:
            gunluge_yaz(f"Ayar yazılamadı: {e}")

    def profil_yukle(self):
        ad = self.v_profil.get()
        if ad in self.profiller:
            self.t_kural.delete("1.0", "end")
            self.t_kural.insert("1.0", self.profiller[ad])

    def profil_kaydet(self):
        ad = simpledialog.askstring("Şartı kaydet", "Bu şart hangi adla kaydedilsin?",
                                    initialvalue=self.v_profil.get(), parent=self.kok)
        if not ad:
            return
        self.profiller[ad.strip()] = self.t_kural.get("1.0", "end-1c")
        self.c_profil["values"] = list(self.profiller)
        self.v_profil.set(ad.strip())
        self._ayar_yaz()

    def profil_sil(self):
        ad = self.v_profil.get()
        if ad in self.profiller and messagebox.askyesno("Sil", f"'{ad}' silinsin mi?", parent=self.kok):
            del self.profiller[ad]
            self.c_profil["values"] = list(self.profiller)
            self.v_profil.set("")
            self._ayar_yaz()

    def kapat(self):
        if self.calisiyor and not messagebox.askyesno("Çıkış", "İşlem sürüyor. Yine de çıkılsın mı?"):
            return
        self.durdur.set()
        self._ayar_yaz()
        self.kok.destroy()

    # ------------------------------------------------------------------ klasörler
    def klasor_sec(self):
        d = filedialog.askdirectory(title="PDF'lerin bulunduğu klasör", initialdir=self.v_klasor.get() or None)
        if d:
            d = os.path.normpath(d)
            self.v_klasor.set(d)
            self.v_cikti.set(os.path.join(d, "Adlandirilmis"))

    def cikti_sec(self):
        d = filedialog.askdirectory(title="Adlandırılmış kopyaların konacağı klasör",
                                    initialdir=self.v_cikti.get() or self.v_klasor.get() or None)
        if d:
            self.v_cikti.set(os.path.normpath(d))

    def _pdfleri_bul(self, klasor: str, cikti: str) -> list[tuple[str, str]]:
        cikti_n = os.path.normcase(os.path.abspath(cikti)) if cikti else ""
        sonuc = []
        if self.v_alt.get():
            for kok, dizinler, dosyalar in os.walk(klasor):
                dizinler[:] = sorted(d for d in dizinler
                                     if os.path.normcase(os.path.abspath(os.path.join(kok, d))) != cikti_n)
                for f in dosyalar:
                    if f.lower().endswith(".pdf"):
                        y = os.path.join(kok, f)
                        sonuc.append((y, os.path.relpath(y, klasor)))
        else:
            for f in os.listdir(klasor):
                y = os.path.join(klasor, f)
                if f.lower().endswith(".pdf") and os.path.isfile(y):
                    sonuc.append((y, f))
        sonuc.sort(key=lambda x: motor.katla(x[1]))
        return sonuc

    def _sayfa(self) -> int:
        try:
            return max(0, int(self.v_sayfa.get()))
        except (tk.TclError, ValueError):
            return 3

    # ------------------------------------------------------------------ iş yönetimi
    def _basla(self, hedef, *arg):
        self.calisiyor = True
        self.durdur.clear()
        self.bas_zamani = time.time()
        for b in (self.b_onizle, self.b_kopyala, self.b_metin):
            b.configure(state="disabled")
        self.b_durdur.configure(state="normal")
        self.kok.configure(cursor="watch")

        def calis():
            try:
                hedef(*arg)
            except Exception as e:  # beklenmeyen hata: ekranda göster
                gunluge_yaz(traceback.format_exc())
                self.kuyruk.put(("hata", f"Beklenmeyen hata: {e}"))
            finally:
                self.kuyruk.put(("bitti", hedef.__name__))
        threading.Thread(target=calis, daemon=True).start()

    def _kuyruk_isle(self):
        try:
            for _ in range(500):
                mesaj = self.kuyruk.get_nowait()
                tur = mesaj[0]
                if tur == "ilerleme":
                    _, i, n, metin = mesaj
                    self.p_bar.configure(maximum=max(n, 1), value=i)
                    gecen = time.time() - self.bas_zamani
                    kalan = f"  |  kalan ~{sure_yaz(gecen / i * (n - i))}" if i and i < n else ""
                    self.l_durum.configure(text=f"{i} / {n}  –  {metin}  |  geçen {sure_yaz(gecen)}{kalan}")
                elif tur == "satir":
                    self._satir_goster(mesaj[1])
                elif tur == "durum":
                    self.l_durum.configure(text=mesaj[1])
                elif tur == "hata":
                    if self.otomatik:
                        self.otomatik_hatalar.append(mesaj[1])
                    else:
                        messagebox.showerror(UYGULAMA, mesaj[1], parent=self.kok)
                elif tur == "pencere":
                    mesaj[1]()
                elif tur == "bitti":
                    self._bitti(mesaj[1])
        except queue.Empty:
            pass
        except tk.TclError:  # pencere kapandı
            return
        self.kok.after(100, self._kuyruk_isle)

    def _bitti(self, ad: str):
        self.calisiyor = False
        self.kok.configure(cursor="")
        for b in (self.b_onizle, self.b_metin):
            b.configure(state="normal")
        self.b_durdur.configure(state="disabled")
        if ad == "_onizle_is":
            self._benzersizlestir()
            self._ozet_yaz(sure_yaz(time.time() - self.bas_zamani))
            if self.otomatik:
                self.kok.after(300, lambda: self.kopyala(sor=False))
        elif ad == "_kopyala_is" and self.otomatik:
            self._otomatik_bitir()
            return
        self.b_kopyala.configure(state="normal" if any(self._kopyalanacak(s) for s in self.satirlar) else "disabled")

    # ------------------------------------------------------------------ önizleme
    def onizle(self):
        klasor = self.v_klasor.get().strip()
        if not klasor or not os.path.isdir(klasor):
            messagebox.showwarning(UYGULAMA, "Önce PDF'lerin bulunduğu klasörü seçin.", parent=self.kok)
            return
        try:
            kurallar = motor.kurallari_coz(self.t_kural.get("1.0", "end-1c"))
        except motor.SablonHatasi as e:
            messagebox.showerror("Kuralda hata", str(e) + "\n\nYardım için 'Nasıl yazılır?' düğmesine bakın.",
                                 parent=self.kok)
            return
        if not self.v_cikti.get().strip():
            self.v_cikti.set(os.path.join(klasor, "Adlandirilmis"))
        dosyalar = self._pdfleri_bul(klasor, self.v_cikti.get().strip())
        if not dosyalar:
            messagebox.showinfo(UYGULAMA, "Bu klasörde PDF bulunamadı.", parent=self.kok)
            return
        self._ayar_yaz()
        self.agac.delete(*self.agac.get_children())
        self.satirlar = [Satir(y, g) for y, g in dosyalar]
        for i, s in enumerate(self.satirlar):
            self.agac.insert("", "end", iid=str(i), values=("✓", i + 1, s.goreli, "", "", "okunacak…"),
                             tags=("bekliyor",))
        self._basla(self._onizle_is, kurallar, self._sayfa(), self.v_ocr.get())

    def _metin_al(self, yol: str, sayfa: int, ocr: bool) -> tuple[str, int, int]:
        st = os.stat(yol)
        anahtar = (yol, st.st_mtime, st.st_size, sayfa, ocr)
        if anahtar not in self.onbellek:
            self.onbellek[anahtar] = motor.metin_cikar(yol, sayfa, ocr)
        return self.onbellek[anahtar]

    def _onizle_is(self, kurallar, sayfa, ocr):
        n = len(self.satirlar)
        ocr_uyari = None
        for i, s in enumerate(self.satirlar):
            if self.durdur.is_set():
                self.kuyruk.put(("durum", f"Durduruldu ({i} / {n})."))
                break
            self.kuyruk.put(("ilerleme", i, n, s.goreli + ("  (okunuyor…)" if ocr else "")))
            try:
                metin, sayfa_sayisi, s.ocr = self._metin_al(s.yol, sayfa, ocr)
                baglam = {"eskiad": os.path.splitext(os.path.basename(s.yol))[0], "sira": i + 1,
                          "sayfa": sayfa_sayisi}
                r = motor.ad_uret(metin, kurallar, baglam)
                s.taban, s.kural = r.yeni_ad, (r.kural.aciklama if r.kural else "")
                if r.yeni_ad is None:
                    s.tur, s.durum = ("uymadi" if r.kural is None else "hata"), r.hata
                    if not metin.strip():
                        s.durum = "PDF'te okunabilir yazı yok" + ("" if ocr else " (OCR kapalı)")
                elif r.eksik:
                    s.tur, s.durum = "eksik", "Bulunamadı: " + ", ".join(r.eksik)
                else:
                    s.tur, s.durum = "ok", "Hazır"
                if s.ocr:
                    s.durum += f"  [OCR: {s.ocr} sayfa]"
            except Exception as e:
                gunluge_yaz(f"{s.yol}: {traceback.format_exc()}")
                s.taban, s.tur, s.durum = None, "hata", f"Okunamadı: {e}"
                if "OCR" in str(e) and ocr_uyari is None:
                    ocr_uyari = str(e)
            self.kuyruk.put(("satir", i))
            self.kuyruk.put(("ilerleme", i + 1, n, s.goreli))
        if ocr_uyari:
            self.kuyruk.put(("hata", "Taranmış PDF'ler okunamadı:\n" + ocr_uyari))

    def _kopyalanacak(self, s: Satir) -> bool:
        return s.sec and s.taban is not None and (s.tur in ("ok", "elle") or (s.tur == "eksik" and not self.v_eksik.get()))

    def _benzersizlestir(self):
        cikti = self.v_cikti.get().strip()
        kullanilan: set[str] = set()
        if os.path.isdir(cikti):
            kullanilan = {motor.katla(os.path.splitext(f)[0]) for f in os.listdir(cikti)}
        for i, s in enumerate(self.satirlar):
            s.yeni = motor.benzersiz(s.taban, kullanilan) if self._kopyalanacak(s) else s.taban
            self._satir_goster(i)

    def _satir_goster(self, i: int):
        s = self.satirlar[i]
        ad = (s.yeni or s.taban)
        etiketler = [s.tur] + ([] if self._kopyalanacak(s) else ["haric"])
        self.agac.item(str(i), values=("✓" if s.sec else "", i + 1, s.goreli, (ad + ".pdf") if ad else "—",
                                       s.kural, s.durum), tags=etiketler)

    def _ozet_yaz(self, sure=""):
        hazir = sum(self._kopyalanacak(s) for s in self.satirlar)
        say = {t: sum(s.tur == t for s in self.satirlar) for t in ("eksik", "hata", "uymadi")}
        parca = [f"{len(self.satirlar)} PDF", f"{hazir} kopyalanacak"]
        parca += [f"{say['eksik']} eksik alanlı"] if say["eksik"] else []
        parca += [f"{say['uymadi']} kurala uymayan"] if say["uymadi"] else []
        parca += [f"{say['hata']} hatalı"] if say["hata"] else []
        self.l_ozet.configure(text="  •  ".join(parca))
        if sure:
            self.l_durum.configure(text=f"Önizleme bitti ({sure}). Listeyi kontrol edin; yeni adı değiştirmek için "
                                        f"çift tıklayın. Sonra 'Kopyala ve adlandır'.")

    def _eksik_degisti(self):
        if self.satirlar and not self.calisiyor:
            self._benzersizlestir()
            self._ozet_yaz()
            self.b_kopyala.configure(state="normal" if any(self._kopyalanacak(s) for s in self.satirlar)
                                     else "disabled")

    def _agac_tik(self, e):
        if self.agac.identify_region(e.x, e.y) == "cell" and self.agac.identify_column(e.x) == "#1":
            self._sec_degistir(self.agac.identify_row(e.y))
            return "break"

    def _sec_degistir(self, iid):
        if not iid or self.calisiyor:
            return
        s = self.satirlar[int(iid)]
        s.sec = not s.sec
        self._eksik_degisti()

    def _agac_cift(self, e):
        iid = self.agac.identify_row(e.y)
        if not iid or self.calisiyor or self.agac.identify_column(e.x) == "#1":
            return
        s = self.satirlar[int(iid)]
        d = simpledialog.askstring("Yeni ad", f"{s.goreli}\n\nYeni ad (.pdf olmadan):",
                                   initialvalue=s.yeni or s.taban or "", parent=self.kok)
        if d is None:
            return
        d = motor.dosya_adi_temizle(d.removesuffix(".pdf").removesuffix(".PDF"))
        if d:
            s.taban, s.tur, s.sec = d, "elle", True
            s.durum = "Elle yazıldı"
            self._eksik_degisti()

    # ------------------------------------------------------------------ kopyalama
    def kopyala(self, sor: bool = True):
        cikti = self.v_cikti.get().strip()
        klasor = self.v_klasor.get().strip()
        if not cikti:
            messagebox.showwarning(UYGULAMA, "Kopyaların konacağı klasörü seçin.", parent=self.kok)
            return
        if os.path.normcase(os.path.abspath(cikti)) == os.path.normcase(os.path.abspath(klasor)):
            messagebox.showwarning(UYGULAMA, "Kopyaların konacağı klasör, PDF klasörüyle aynı olamaz.\n"
                                   "Başka bir klasör seçin.", parent=self.kok)
            return
        try:
            os.makedirs(cikti, exist_ok=True)
        except OSError as e:
            messagebox.showerror(UYGULAMA, f"Klasör oluşturulamadı:\n{e}", parent=self.kok)
            return
        self._benzersizlestir()  # klasöre bu arada dosya eklenmiş olabilir
        isler = [(i, s) for i, s in enumerate(self.satirlar) if self._kopyalanacak(s)]
        if not isler:
            messagebox.showinfo(UYGULAMA, "Kopyalanacak dosya yok.", parent=self.kok)
            return
        self._basla(self._kopyala_is, isler, cikti)

    def _kopyala_is(self, isler, cikti):
        n, tamam, hatalar = len(isler), 0, []
        rapor = []
        for k, (i, s) in enumerate(isler):
            if self.durdur.is_set():
                break
            self.kuyruk.put(("ilerleme", k, n, f"kopyalanıyor: {s.yeni}.pdf"))
            hedef = os.path.join(cikti, s.yeni + ".pdf")
            try:
                if os.path.exists(hedef):
                    raise FileExistsError("hedefte aynı adlı dosya var")
                shutil.copy2(s.yol, hedef)
                s.durum, s.tur = "✔ Kopyalandı", "ok"
                tamam += 1
                rapor.append((s.goreli, s.yeni + ".pdf", s.kural, "Kopyalandı"))
            except Exception as e:
                s.durum, s.tur = f"Kopyalanamadı: {e}", "hata"
                hatalar.append(f"{s.goreli}: {e}")
                rapor.append((s.goreli, s.yeni + ".pdf", s.kural, f"Hata: {e}"))
            self.kuyruk.put(("satir", i))
            self.kuyruk.put(("ilerleme", k + 1, n, f"kopyalandı: {s.yeni}.pdf"))
        for s in self.satirlar:
            if not any(s is x for _, x in isler):
                rapor.append((s.goreli, "", s.kural, "Kopyalanmadı: " + (s.durum or "hariç tutuldu")))
        try:
            with open(os.path.join(cikti, RAPOR_ADI), "w", newline="", encoding="utf-8-sig") as f:
                w = csv.writer(f, delimiter=";")
                w.writerow(["Eski ad", "Yeni ad", "Kural", "Sonuç"])
                w.writerows(rapor)
        except OSError as e:
            hatalar.append(f"Rapor yazılamadı: {e}")
        self.son_kopya = (tamam, hatalar, cikti)
        durduruldu = " (durduruldu)" if self.durdur.is_set() else ""
        self.kuyruk.put(("durum", f"{tamam} dosya kopyalandı{durduruldu}, {len(hatalar)} hata.  Klasör: {cikti}"))
        if not self.otomatik:
            self.kuyruk.put(("pencere", self._kopya_sonucu))

    def _kopya_sonucu(self):
        tamam, hatalar, cikti = self.son_kopya
        metin = f"{tamam} dosya adlandırılarak kopyalandı.\n\n{cikti}"
        if hatalar:
            metin += f"\n\n{len(hatalar)} hata:\n" + "\n".join(hatalar[:15]) + ("\n…" if len(hatalar) > 15 else "")
        metin += "\n\nKlasör açılsın mı?"
        if messagebox.askyesno(UYGULAMA, metin, parent=self.kok) and hasattr(os, "startfile"):
            os.startfile(cikti)

    # ------------------------------------------------------------------ metin görüntüleme
    def metin_goster(self):
        sec = self.agac.focus()
        if sec:
            yol = self.satirlar[int(sec)].yol
        else:
            yol = filedialog.askopenfilename(title="Metni görülecek PDF", filetypes=[("PDF", "*.pdf")],
                                             initialdir=self.v_klasor.get() or None)
            if not yol:
                return
        sayfa, ocr = self._sayfa(), self.v_ocr.get()

        def is_():
            self.kuyruk.put(("ilerleme", 0, 1, f"metin okunuyor: {os.path.basename(yol)}"))
            try:
                metin, n, o = self._metin_al(yol, sayfa, ocr)
                self.kuyruk.put(("pencere", lambda: self._metin_penceresi(yol, metin, n, o)))
            except Exception as e:
                self.kuyruk.put(("hata", f"Okunamadı: {e}"))
            self.kuyruk.put(("ilerleme", 1, 1, "metin okundu"))
        self._basla(is_)

    def _metin_penceresi(self, yol, metin, n, o):
        p = tk.Toplevel(self.kok)
        p.title(f"Programın gördüğü metin – {os.path.basename(yol)}")
        p.geometry("760x640")
        ust = ttk.Frame(p, padding=6)
        ust.pack(fill="x")
        bilgi = f"{n} sayfa" + (f", {o} sayfa OCR ile okundu" if o else "")
        ttk.Label(ust, text=bilgi + ".  Bir yazıyı seçip:").pack(side="left")
        t = tk.Text(p, wrap="none", font=("Consolas", 10), padx=8, pady=8)

        def secili():
            try:
                return " ".join(t.get("sel.first", "sel.last").split())
            except tk.TclError:
                messagebox.showinfo(UYGULAMA, "Önce metinden bir yazı seçin (fareyle sürükleyin).", parent=p)
                return ""

        def ekle(kalip):
            s = secili()
            if s:
                self._ekle(kalip.format(s))

        def kosul():
            s = secili()
            if s:
                bas = self.t_kural.index("insert linestart")
                son = self.t_kural.index("insert lineend")
                satir = self.t_kural.get(bas, son)
                satir = satir.split("=>", 1)[1].strip() if "=>" in satir else satir
                self.t_kural.delete(bas, son)
                self.t_kural.insert(bas, f"{s} => {satir}")

        ttk.Button(ust, text="Etiket olarak ekle", command=lambda: ekle("{{etiket:{}}}")).pack(side="left", padx=4)
        ttk.Button(ust, text="Koşul olarak ekle", command=kosul).pack(side="left")
        ttk.Button(ust, text="Düz yazı olarak ekle", command=lambda: ekle("{}")).pack(side="left", padx=4)
        ys = ttk.Scrollbar(p, command=t.yview)
        t.configure(yscrollcommand=ys.set)
        ys.pack(side="right", fill="y")
        t.pack(fill="both", expand=True)
        t.insert("1.0", metin if metin.strip() else "(Bu PDF'te okunabilir yazı bulunamadı.)")
        t.bind("<Key>", lambda e: None if (e.state & 4 and e.keysym.lower() in ("c", "a")) else "break")

    # ------------------------------------------------------------------ otomatik deneme (CI)
    def _otomatik_basla(self):
        klasor, cikti, kural_dosyasi, _ = self.otomatik
        self.v_klasor.set(klasor)
        self.v_cikti.set(cikti)
        self.v_alt.set(False)
        with open(kural_dosyasi, encoding="utf-8") as f:
            self.t_kural.delete("1.0", "end")
            self.t_kural.insert("1.0", f.read())
        self.onizle()

    def _otomatik_bitir(self):
        sonuc = {"dosyalar": [{"eski": s.goreli, "yeni": s.yeni, "durum": s.durum, "tur": s.tur}
                              for s in self.satirlar], "hatalar": self.otomatik_hatalar}
        with open(self.otomatik[3], "w", encoding="utf-8") as f:
            json.dump(sonuc, f, ensure_ascii=False, indent=1)
        self.kok.destroy()


def oz_test(rapor_yolu: str) -> int:
    """Pencere açmadan, taranmış bir PDF dahil motoru ve OCR'ı dener (CI için)."""
    import tempfile
    import pymupdf
    satirlar = []
    kod = 0
    try:
        tmp = tempfile.mkdtemp()
        d = pymupdf.open()
        s = d.new_page()
        s.insert_htmlbox(pymupdf.Rect(50, 50, 550, 400),
                         "<p style='font-size:28px'>FATURA</p><p style='font-size:20px'>Fatura No: ABC2024000000123"
                         "</p><p style='font-size:20px'>Fatura Tarihi: 05.03.2024</p>")
        pix = s.get_pixmap(dpi=200)
        tarama = pymupdf.open()
        tarama.new_page(width=s.rect.width, height=s.rect.height).insert_image(s.rect, stream=pix.tobytes("png"))
        yol = os.path.join(tmp, "taranmis.pdf")
        tarama.save(yol)
        import ocr
        satirlar.append("OCR dili: " + ocr.dil())
        sonuc = {}

        def is_():  # arayüzdeki gibi ayrı bir iş parçacığında
            try:
                sonuc["m"] = motor.metin_cikar(yol, 3, True)
            except Exception:
                sonuc["h"] = traceback.format_exc()
        t = threading.Thread(target=is_)
        t.start()
        t.join(120)
        if "h" in sonuc:
            raise RuntimeError(sonuc["h"])
        metin, n, o = sonuc["m"]
        satirlar.append(f"OCR sayfa: {o}\n--- metin ---\n{metin}\n---")
        r = motor.ad_uret(metin, motor.kurallari_coz("{etiket:Fatura No|rakam|son:3}_{tarih|bicim:YYYY-AA-GG}"), {})
        satirlar.append(f"Üretilen ad: {r.yeni_ad}  eksik: {r.eksik}")
        if o != 1 or r.yeni_ad != "123_2024-03-05":
            satirlar.append("BEKLENEN: 123_2024-03-05")
            kod = 2
    except Exception:
        satirlar.append(traceback.format_exc())
        kod = 1
    with open(rapor_yolu, "w", encoding="utf-8") as f:
        f.write("\n".join(satirlar) + f"\nSONUC: {'TAMAM' if kod == 0 else 'HATA'}\n")
    return kod


def main():
    if len(sys.argv) >= 3 and sys.argv[1] == "--oztest":
        sys.exit(oz_test(sys.argv[2]))
    otomatik = sys.argv[2:6] if len(sys.argv) >= 6 and sys.argv[1] == "--otomatik" else None
    if sys.platform == "win32":
        try:
            import ctypes
            ctypes.windll.shcore.SetProcessDpiAwareness(1)
        except Exception:
            pass
    kok = tk.Tk()
    try:
        kok.iconbitmap(os.path.join(getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__))), "ikon.ico"))
    except tk.TclError:
        pass

    def rapor(*a):
        gunluge_yaz("".join(traceback.format_exception(*a)))
        messagebox.showerror(UYGULAMA, f"Beklenmeyen hata:\n{a[1]}\n\nAyrıntı: {GUNLUK}")
    kok.report_callback_exception = rapor
    Uygulama(kok, otomatik)
    kok.mainloop()


if __name__ == "__main__":
    main()
