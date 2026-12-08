"""Kaynak Haritası ve Kaynak Listesi programı — web arayüzü.

Çalıştırma:  python app.py   →  tarayıcıda http://127.0.0.1:5000
"""
import os
import sys

# Pencereli .exe'de konsol yoktur: çıktıyı ve olası hataları bir günlük dosyasına yaz
if getattr(sys, "frozen", False):
    _gunluk_klasor = os.path.join(os.environ.get("LOCALAPPDATA") or os.path.expanduser("~"), "KaynakHaritasi")
    os.makedirs(_gunluk_klasor, exist_ok=True)
    _gunluk = open(os.path.join(_gunluk_klasor, "gunluk.txt"), "w", encoding="utf-8", buffering=1)
    sys.stdout = sys.stderr = _gunluk

import json
import re
import sys
import threading
import time
import uuid
import webbrowser

import pymupdf
from flask import Flask, abort, jsonify, render_template, request, send_file
import io

from cikti import excel_olustur, harita_olustur
from sablonlar import SABLONLAR, sablon
from tespit import numarala, tespit_et

if sys.stdout is None or sys.stderr is None:  # pencereli .exe'de konsol yok
    sys.stdout = sys.stderr = open(os.devnull, "w")

if getattr(sys, "frozen", False):  # .exe olarak çalışıyor (PyInstaller)
    KAYNAK = sys._MEIPASS
    KOK = os.path.dirname(sys.executable)
else:
    KAYNAK = KOK = os.path.dirname(os.path.abspath(__file__))
VERI = os.path.join(os.environ.get("LOCALAPPDATA") or os.path.expanduser("~"), "KaynakHaritasi", "veri") if getattr(sys, "frozen", False) \
    else os.path.join(KOK, "veri")
os.makedirs(VERI, exist_ok=True)

app = Flask(__name__, template_folder=os.path.join(KAYNAK, "templates"), static_folder=os.path.join(KAYNAK, "static"))
app.config["MAX_CONTENT_LENGTH"] = 500 * 1024 * 1024
ZOOM = 2.0  # sayfa görüntüsü çözünürlüğü (2 = 144 dpi)


def _yol(doc_id, ek=""):
    if not re.fullmatch(r"[a-f0-9]{32}", doc_id or ""):
        abort(400)
    return os.path.join(VERI, doc_id + ek)


def _dosya_adi(ad, ek):
    temel = os.path.splitext(os.path.basename(ad or "cizim"))[0]
    temel = re.sub(r"[^\w\-. ]", "_", temel)[:80] or "cizim"
    return f"{temel}{ek}"


@app.get("/")
def anasayfa():
    return render_template("index.html", sablonlar={
        k: {"ad": v["ad"], "onek": v["onek"], "saha_onek": v["saha_onek"], "sutunlar": v["sutunlar"],
            "varsayilan": v["varsayilan"], "basamak": v.get("basamak", 0), "siniflar": v.get("siniflar")}
        for k, v in SABLONLAR.items()})


def _hazirla(yol, tur, uc, adlar, ilerleme=None):
    """Tespit + varsayılan alanlar + numaralandırma."""
    kaynaklar, bilgi, sayfa_bilgi = tespit_et(yol, tur, uc, adlar, ilerleme=ilerleme)
    sb = sablon(tur)
    for k in kaynaklar:
        al = dict(sb["varsayilan"])
        bom = sayfa_bilgi[k["sayfa"]].get("bom") or {}
        pozlar = re.findall(r"Poz\s?(\w+)", k.get("alanlar", {}).get("parca", ""))
        malz = []
        for p in pozlar:
            m = (bom.get(p) or {}).get("malzeme")
            if m and m not in malz:
                malz.append(m)
        if malz:
            al["malzeme"] = " / ".join(malz)
        elif bilgi.get("malzeme"):
            al["malzeme"] = bilgi["malzeme"]
        if bilgi.get("hat_no") and tur == "boru":
            al["hat_no"] = bilgi["hat_no"]
        al.update({a: b for a, b in k.get("alanlar", {}).items() if b})
        k["alanlar"] = al
        k["id"] = uuid.uuid4().hex[:8]
        if tur == "celik" and not k.get("sinif"):
            k["sinif"] = "FW"
    if kaynaklar and all(k.get("mevcut_no") or k.get("kaynak") == "mevcut haritadan" for k in kaynaklar):
        for k in kaynaklar:
            k["no"] = k.get("mevcut_no") or k["no"]
    else:
        satir = max((max(p["w"], p["h"]) for p in _boyutlar(yol)), default=1000) / 60
        numarala(kaynaklar, sb["onek"], sb["saha_onek"], basamak=sb.get("basamak", 0),
                 sayfa_basina=(tur == "celik"), satir=satir)
    for k in kaynaklar:  # tipik kopyalara hangi sembollü kaynağın tekrarı olduğunu yaz
        k.pop("_sembol", None)
        k.pop("_skor", None)
        aday = k["alanlar"].pop("_parca_aday", None)
        if aday and not k["alanlar"].get("aciklama"):
            k["alanlar"]["aciklama"] = f"Birleşen parça adayları: {aday} (ölçüye göre ayırt edilemedi)"
        asil = k.pop("_asil", None)
        if asil is not None and not k["alanlar"].get("aciklama"):
            k["alanlar"]["aciklama"] = f"Tipik: {asil.get('no', '')} ile aynı birleşim (sembol yok)"
    return kaynaklar, bilgi, sayfa_bilgi


def _boyutlar(yol):
    doc = pymupdf.open(yol)
    r = [{"w": p.rect.width, "h": p.rect.height} for p in doc]
    doc.close()
    return r


ISLER = {}  # arka plan işleri: is_id -> durum sözlüğü
ISLER_KILIT = threading.Lock()


def _is_guncelle(is_id, **kw):
    with ISLER_KILIT:
        ISLER[is_id].update(kw)


def _yukle_isi(is_id, gecici, tur, uc):
    """Yüklenen dosyaları birleştirir ve kaynak tespiti yapar; ilerlemeyi ISLER'e yazar."""
    import shutil
    try:
        dosyalar = sorted(os.listdir(gecici), key=lambda a: a.lower())
        gercek = ISLER[is_id]["adlar"]
        doc_id = uuid.uuid4().hex
        yol = _yol(doc_id, ".pdf")
        birlesik = pymupdf.open()
        adlar, hatali = [], []
        n = len(dosyalar)
        for i, f in enumerate(dosyalar):
            ad_ = gercek.get(f, f)
            _is_guncelle(is_id, asama="birlestir", i=i, n=n, dosya=ad_)
            try:
                d = pymupdf.open(os.path.join(gecici, f))
                birlesik.insert_pdf(d, annots=True)
                adlar += [ad_] * len(d)
                d.close()
            except Exception as e:
                print("Açılamadı:", ad_, e)
                hatali.append(ad_)
        if not len(birlesik):
            _is_guncelle(is_id, durum="hata", hata="Dosya okunamadı. Geçerli bir PDF seçin.")
            return
        _is_guncelle(is_id, asama="kaydet", i=n, n=n, dosya="")
        birlesik.save(yol, garbage=3, deflate=True)
        metin_var = any(p.get_text().strip() for p in birlesik)
        birlesik.close()
        ad = adlar[0] if n == 1 else f"Proje ({n} çizim)"
        with open(_yol(doc_id, ".json"), "w", encoding="utf-8") as fh:
            json.dump({"ad": ad, "adlar": adlar}, fh)
        _is_guncelle(is_id, asama="tespit", i=0, n=len(adlar), dosya="", tespit_baslangic=time.time())
        kaynaklar, bilgi, sayfa_bilgi = _hazirla(
            yol, tur, uc, adlar, ilerleme=lambda i, n_, d: _is_guncelle(is_id, i=i, n=n_, dosya=d))
        uyarilar = []
        if hatali:
            uyarilar.append("Açılamayan dosyalar: " + ", ".join(hatali))
        bozuk = [f"{s_.get('dosya') or ('Sayfa ' + str(j + 1))}" for j, s_ in enumerate(sayfa_bilgi) if s_.get("hata")]
        if bozuk:
            uyarilar.append(f"{len(bozuk)} çizimde tespit hatası oldu (atlandı, elle ekleyebilirsiniz): "
                            + ", ".join(bozuk[:10]) + (" …" if len(bozuk) > 10 else ""))
        if not metin_var:
            uyarilar.append("Bu PDF'te seçilebilir yazı yok (taranmış olabilir). Otomatik tespit sınırlı; "
                            "kaynakları çizim üzerine tıklayarak ekleyebilirsiniz.")
        elif not kaynaklar:
            uyarilar.append("Otomatik tespit kaynak bulamadı. Çizime tıklayarak kaynak ekleyebilirsiniz.")
        sonuc = dict(doc_id=doc_id, ad=ad, sayfalar=_boyutlar(yol), kaynaklar=kaynaklar, bilgi=bilgi,
                     sayfa_bilgi=sayfa_bilgi, uyari=" ".join(uyarilar) or None)
        _is_guncelle(is_id, durum="bitti", asama="bitti", i=len(adlar), sonuc=sonuc)
    except Exception as e:
        import traceback
        traceback.print_exc()
        _is_guncelle(is_id, durum="hata", hata=f"İşlem sırasında hata: {type(e).__name__}: {e}")
    finally:
        shutil.rmtree(gecici, ignore_errors=True)


@app.post("/api/yukle")
def yukle():
    """Dosyaları hemen diske yazar, işi arka planda başlatır ve iş numarasını döner.
    İlerleme /api/is/<is_id> ile izlenir."""
    import tempfile
    dosyalar = [f for f in request.files.getlist("pdf") if f and f.filename]
    if not dosyalar:
        return jsonify(hata="PDF dosyası seçilmedi."), 400
    tur = request.form.get("tur", "celik")
    uc = request.form.get("uc", "1") == "1"
    gecici = tempfile.mkdtemp(prefix="yukle_", dir=VERI)
    adlar = {}
    for j, f in enumerate(dosyalar):
        # sıralama için dosya adını koru, çakışmayı önlemek için sıra no ekle
        guvenli = f"{os.path.basename(f.filename)}__{j:05d}.pdf"
        f.save(os.path.join(gecici, guvenli))
        adlar[guvenli] = f.filename
    is_id = uuid.uuid4().hex[:12]
    with ISLER_KILIT:
        ISLER[is_id] = {"durum": "calisiyor", "asama": "birlestir", "i": 0, "n": len(dosyalar),
                        "dosya": "", "baslangic": time.time(), "adlar": adlar}
    threading.Thread(target=_yukle_isi, args=(is_id, gecici, tur, uc), daemon=True).start()
    return jsonify(is_id=is_id)


@app.get("/api/is/<is_id>")
def is_durumu(is_id):
    with ISLER_KILIT:
        d = ISLER.get(is_id)
        if d is None:
            return jsonify(hata="İş bulunamadı (program yeniden başlatılmış olabilir)."), 404
        cevap = {k: v for k, v in d.items() if k != "adlar"}
        if d["durum"] != "calisiyor":
            ISLER.pop(is_id, None)  # sonuç bir kez teslim edilir
    cevap["simdi"] = time.time()
    return jsonify(cevap)


@app.post("/api/tespit")
def yeniden_tespit():
    """Yeniden tespiti arka planda çalıştırır; ilerleme /api/is/<is_id> ile izlenir."""
    v = request.get_json()
    doc_id = v.get("doc_id")
    yol = _yol(doc_id, ".pdf")
    if not os.path.exists(yol):
        abort(404)
    try:
        with open(_yol(doc_id, ".json"), encoding="utf-8") as fh:
            adlar = json.load(fh).get("adlar")
    except OSError:
        adlar = None
    is_id = uuid.uuid4().hex[:12]
    with ISLER_KILIT:
        ISLER[is_id] = {"durum": "calisiyor", "asama": "tespit", "i": 0, "n": 0, "dosya": "",
                        "baslangic": time.time(), "tespit_baslangic": time.time()}

    def calis():
        try:
            kaynaklar, bilgi, sayfa_bilgi = _hazirla(
                yol, v.get("tur", "celik"), v.get("uc", True), adlar,
                ilerleme=lambda i, n_, d: _is_guncelle(is_id, i=i, n=n_, dosya=d))
            _is_guncelle(is_id, durum="bitti", asama="bitti",
                         sonuc=dict(kaynaklar=kaynaklar, bilgi=bilgi, sayfa_bilgi=sayfa_bilgi))
        except Exception as e:
            import traceback
            traceback.print_exc()
            _is_guncelle(is_id, durum="hata", hata=f"Tespit sırasında hata: {type(e).__name__}: {e}")

    threading.Thread(target=calis, daemon=True).start()
    return jsonify(is_id=is_id)


@app.post("/api/yerlestir")
def yerlestir():
    """Bir sayfadaki etiket kutularını çizimde boş yerlere yeniden yerleştirir."""
    from tespit import SayfaVeri
    from yerlesim import etiketleri_yerlestir
    v = request.get_json()
    yol = _yol(v.get("doc_id"), ".pdf")
    if not os.path.exists(yol):
        abort(404)
    n = int(v.get("sayfa", 0))
    doc = pymupdf.open(yol)
    sv = SayfaVeri(doc[n])
    ks = [k for k in v["kaynaklar"] if k.get("sayfa") == n]
    etiketleri_yerlestir(sv, ks)
    doc.close()
    return jsonify(kaynaklar=[{"id": k["id"], "dx": k["dx"], "dy": k["dy"]} for k in ks])


@app.get("/api/sayfa/<doc_id>/<int:n>.png")
def sayfa_resmi(doc_id, n):
    png = _yol(doc_id, f"_{n}.png")
    if not os.path.exists(png):
        yol = _yol(doc_id, ".pdf")
        if not os.path.exists(yol):
            abort(404)
        doc = pymupdf.open(yol)
        if n >= len(doc):
            abort(404)
        page = doc[n]
        z = ZOOM
        enbuyuk = max(page.rect.width, page.rect.height)
        if enbuyuk * z > 6000:  # A0 gibi büyük paftalarda belleği koru
            z = 6000 / enbuyuk
        page.get_pixmap(matrix=pymupdf.Matrix(z, z), alpha=False).save(png)
        doc.close()
    return send_file(png, mimetype="image/png", max_age=3600)


def _ad(doc_id):
    try:
        with open(_yol(doc_id, ".json"), encoding="utf-8") as fh:
            return json.load(fh).get("ad")
    except OSError:
        return None


@app.post("/api/excel")
def excel():
    v = request.get_json()
    veri = excel_olustur(v["kaynaklar"], v.get("tur", "boru"), v.get("bilgi", {}), v.get("sayfa_bilgi"))
    return send_file(io.BytesIO(veri), as_attachment=True,
                     download_name=_dosya_adi(_ad(v.get("doc_id", "")), "_kaynak_listesi.xlsx"),
                     mimetype="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")


@app.post("/api/harita")
def harita():
    v = request.get_json()
    yol = _yol(v.get("doc_id"), ".pdf")
    if not os.path.exists(yol):
        return jsonify(hata="Çizim sunucuda bulunamadı; PDF'i tekrar yükleyin."), 404
    veri = harita_olustur(yol, v["kaynaklar"], float(v.get("boyut", 1.0)), bool(v.get("aciklama", True)))
    return send_file(io.BytesIO(veri), as_attachment=True,
                     download_name=_dosya_adi(_ad(v["doc_id"]), "_kaynak_haritasi.pdf"),
                     mimetype="application/pdf")


@app.post("/api/proje-yukle")
def proje_yukle():
    """Kaydedilmiş proje (.json, PDF gömülü) dosyasını geri yükler."""
    f = request.files.get("proje")
    if not f:
        return jsonify(hata="Dosya seçilmedi"), 400
    v = json.load(f)
    import base64
    doc_id = uuid.uuid4().hex
    with open(_yol(doc_id, ".pdf"), "wb") as fh:
        fh.write(base64.b64decode(v["pdf"]))
    with open(_yol(doc_id, ".json"), "w", encoding="utf-8") as fh:
        json.dump({"ad": v.get("ad")}, fh)
    doc = pymupdf.open(_yol(doc_id, ".pdf"))
    sayfalar = [{"w": p.rect.width, "h": p.rect.height} for p in doc]
    doc.close()
    return jsonify(doc_id=doc_id, ad=v.get("ad"), sayfalar=sayfalar, kaynaklar=v.get("kaynaklar", []),
                   bilgi=v.get("bilgi", {}), tur=v.get("tur", "celik"), sayfa_bilgi=v.get("sayfa_bilgi", []))


@app.get("/api/pdf/<doc_id>")
def pdf_ham(doc_id):
    yol = _yol(doc_id, ".pdf")
    if not os.path.exists(yol):
        abort(404)
    return send_file(yol, mimetype="application/pdf")


class MasaustuApi:
    """Masaüstü penceresinden JavaScript'in çağırdığı işlevler (Kaydet penceresi)."""

    def dosya_kaydet(self, ad, b64):
        import base64
        import webview
        uzanti = os.path.splitext(ad)[1].lower()
        turler = {".xlsx": ("Excel dosyası (*.xlsx)",), ".pdf": ("PDF dosyası (*.pdf)",),
                  ".json": ("Kaynak projesi (*.json)",)}.get(uzanti, ("Tüm dosyalar (*.*)",))
        pencere = webview.windows[0]
        yol = pencere.create_file_dialog(webview.SAVE_DIALOG, save_filename=ad, file_types=turler)
        if not yol:
            return ""
        yol = yol if isinstance(yol, str) else yol[0]
        with open(yol, "wb") as fh:
            fh.write(base64.b64decode(b64))
        return yol


def _bos_port(port):
    import socket
    while True:  # port doluysa (program zaten açık) bir sonrakini dene
        with socket.socket() as s_:
            if s_.connect_ex(("127.0.0.1", port)) != 0:
                return port
        port += 1


def _sunucu(port):
    from werkzeug.serving import make_server
    sunucu = make_server("127.0.0.1", port, app, threaded=True)
    threading.Thread(target=sunucu.serve_forever, daemon=True).start()
    return sunucu


def masaustu(port):
    """Programı kendi penceresinde açar (Windows: Edge WebView2). Olmazsa False döner."""
    try:
        import webview
    except ImportError:
        return False
    _sunucu(port)
    try:
        webview.create_window("Kaynak Haritası & Kaynak Listesi", f"http://127.0.0.1:{port}",
                              js_api=MasaustuApi(), width=1500, height=950, min_size=(1000, 650),
                              maximized=True, confirm_close=False)
        webview.start(private_mode=False)
        return True
    except Exception as e:  # WebView2 yoksa vb.
        print("Masaüstü penceresi açılamadı:", e)
        return None


if __name__ == "__main__":
    port = _bos_port(int(os.environ.get("PORT", 5000)))
    tarayici = "--tarayici" in sys.argv or "--tarayici-acma" in sys.argv
    if not tarayici:
        sonuc = masaustu(port)
        if sonuc:
            sys.exit(0)
        if sonuc is None:  # sunucu zaten çalışıyor; tarayıcıda aç ve beklemeye devam et
            webbrowser.open(f"http://127.0.0.1:{port}")
            threading.Event().wait()
    if "--tarayici-acma" not in sys.argv:
        threading.Timer(1.5, lambda: webbrowser.open(f"http://127.0.0.1:{port}")).start()
    print(f"\n  Kaynak Haritası programı çalışıyor:  http://127.0.0.1:{port}\n  Kapatmak için bu pencereyi kapatın.\n")
    app.run(host="127.0.0.1", port=port, debug=False, threaded=True)
