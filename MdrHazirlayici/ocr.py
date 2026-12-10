"""Vektörel (çizgiye çevrilmiş) yazılı çizimler için OCR.

AutoCAD SHX yazı tipleri PDF'e yazı olarak değil çizgi olarak aktarılır; böyle sayfalarda
PyMuPDF metin bulamaz. Bu modül sayfayı gri tonlamalı resme çevirir, yazı yönüne göre döndürür,
örtüşen karolara bölüp RapidOCR (ONNX) ile okur ve sonuçları pdfmetin'in kelime biçiminde döndürür.

OCR paketi yoksa (kaynaktan çalıştırırken kurulmamışsa) sessizce devre dışı kalır.
"""
from __future__ import annotations

import collections

import pymupdf

DPI = 300
KARO = 1600
ORTUSME = 140

_motor = None
_hata = ""


def kullanilabilir() -> bool:
    return _yukle() is not None


def hata() -> str:
    return _hata


def _yukle():
    global _motor, _hata
    if _motor is not None or _hata:
        return _motor
    try:
        __import__("cv2")
        __import__("numpy")
        from rapidocr_onnxruntime import RapidOCR
        _motor = RapidOCR()
    except Exception as e:  # noqa: BLE001
        _hata = f"OCR yüklenemedi: {type(e).__name__}: {e}"
        _motor = None
    return _motor


def gerekli_mi(sayfa: pymupdf.Page, kelime_sayisi: int) -> bool:
    """Sayfada çok sayıda çizim yolu varken az yazı varsa yazılar çizgiye çevrilmiştir;
    yazısız ve sayfanın çoğunu kaplayan resim varsa taranmış sayfadır."""
    if kelime_sayisi > 600:
        return False
    if kelime_sayisi < 20:
        try:
            alan = abs(sayfa.rect)
            for im in sayfa.get_image_info():
                if abs(pymupdf.Rect(im["bbox"]) & sayfa.rect) > 0.5 * alan:
                    return True
        except Exception:  # noqa: BLE001
            pass
    try:
        yol = len(sayfa.get_cdrawings())
    except Exception:  # noqa: BLE001
        return False
    return yol > 1500 and yol > 8 * max(1, kelime_sayisi)


def _yon(sayfa) -> int | None:
    """Sayfadaki gerçek yazıların yönü: 0 yatay, 1 yukarıdan aşağı, -1 aşağıdan yukarı; yoksa None."""
    say = collections.Counter()
    for b in sayfa.get_text("dict")["blocks"]:
        for ln in b.get("lines", []):
            dx, dy = ln.get("dir", (1, 0))
            say[1 if dy > 0.9 else -1 if dy < -0.9 else 0 if abs(dx) > 0.9 else 9] += 1
    say.pop(9, None)
    return say.most_common(1)[0][0] if say else None


def _dondur(img, yon):
    import cv2
    if yon == 1:
        return cv2.rotate(img, cv2.ROTATE_90_COUNTERCLOCKWISE)
    if yon == -1:
        return cv2.rotate(img, cv2.ROTATE_90_CLOCKWISE)
    return img


def _karolar(h, w):
    adim = KARO - ORTUSME
    ys = list(range(0, max(1, h - ORTUSME), adim))
    xs = list(range(0, max(1, w - ORTUSME), adim))
    return [(y, x) for y in ys for x in xs]


def _oku_resim(motor, img):
    import cv2
    res, _ = motor(cv2.cvtColor(img, cv2.COLOR_GRAY2BGR))
    return res or []


def _yon_tahmin(motor, img) -> int:
    """Gerçek yazı yoksa: en çok mürekkep olan karoyu üç yönde okuyup en iyisini seç."""
    h, w = img.shape
    en, sec = -1, (0, 0)
    for y, x in _karolar(h, w):
        m = int((img[y:y + KARO, x:x + KARO] < 128).sum())
        if m > en:
            en, sec = m, (y, x)
    parca = img[sec[0]:sec[0] + KARO, sec[1]:sec[1] + KARO]
    puan = {}
    for yon in (0, 1, -1):
        r = _oku_resim(motor, _dondur(parca, yon))
        puan[yon] = sum(c * len(t) for _, t, c in r)
    return max(puan, key=puan.get)


def sayfa_oku(sayfa: pymupdf.Page, ilerleme=None) -> list[tuple]:
    """Sayfayı OCR ile okur. Dönüş: (x0, y0, x1, y1, metin) - yatay okunacak şekilde döndürülmüş,
    pt cinsinden koordinatlar. ilerleme(biten_karo, toplam_karo) çağrılır."""
    motor = _yukle()
    if motor is None:
        return []
    import numpy as np
    pix = sayfa.get_pixmap(dpi=DPI, colorspace=pymupdf.csGRAY)
    img = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.h, pix.w)
    yon = _yon(sayfa)
    if yon is None:
        yon = _yon_tahmin(motor, img)
    img = _dondur(img, yon)
    h, w = img.shape
    karolar = _karolar(h, w)
    olcek = 72.0 / DPI
    kelimeler = []
    yari = ORTUSME / 2
    for i, (y, x) in enumerate(karolar):
        parca = img[y:y + KARO, x:x + KARO]
        if parca.size and parca.min() < 160:       # boş karoyu atla
            for kutu, metin, guven in _oku_resim(motor, parca):
                metin = (metin or "").strip()
                if not metin or guven < 0.5:
                    continue
                xs = [p[0] for p in kutu]
                ys = [p[1] for p in kutu]
                cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
                # örtüşme bölgesindeki kutuyu yalnız bir karo yazsın (çekirdek bölge kuralı)
                if (x > 0 and cx < yari) or (y > 0 and cy < yari) or \
                        (x + KARO < w and cx > KARO - yari) or (y + KARO < h and cy > KARO - yari):
                    continue
                kelimeler.append(((x + min(xs)) * olcek, (y + min(ys)) * olcek,
                                  (x + max(xs)) * olcek, (y + max(ys)) * olcek, metin))
        if ilerleme:
            ilerleme(i + 1, len(karolar))
    return kelimeler

