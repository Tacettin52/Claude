"""Taranmış PDF sayfaları için Windows 10/11'in yerleşik OCR motoru (Windows.Media.Ocr).

Ek program kurulumu gerekmez. Türkçe tanıma için Windows'ta Türkçe dil paketi olmalıdır
(Türkçe Windows'ta zaten vardır). Yoksa Windows'un yüklü başka bir OCR dili kullanılır.
"""
from __future__ import annotations

import asyncio
import threading

_kilit = threading.Lock()
_motor = None
_motor_dili = ""
_hazir_thread: set[int] = set()

OCR_DPI = 250


class OcrYok(RuntimeError):
    pass


def _apartman():
    """Her iş parçacığında bir kez Windows Runtime'ı başlat."""
    tid = threading.get_ident()
    if tid in _hazir_thread:
        return
    try:
        from winrt import _winrt  # type: ignore
        _winrt.init_apartment(_winrt.MTA)
    except Exception:
        pass  # zaten başlatılmış olabilir
    _hazir_thread.add(tid)


def _motor_al():
    global _motor, _motor_dili
    if _motor is not None:
        return _motor
    try:
        from winrt.windows.globalization import Language  # type: ignore
        from winrt.windows.media.ocr import OcrEngine  # type: ignore
    except Exception as e:  # Windows dışı ya da paket yok
        raise OcrYok(f"OCR kullanılamıyor (Windows 10/11 gerekir): {e}")
    motor = None
    for kod in ("tr-TR", "tr"):
        try:
            dil = Language(kod)
            if OcrEngine.is_language_supported(dil):
                motor = OcrEngine.try_create_from_language(dil)
                if motor:
                    break
        except Exception:
            pass
    if motor is None:
        motor = OcrEngine.try_create_from_user_profile_languages()
    if motor is None:
        raise OcrYok("Windows'ta OCR dili yüklü değil. Ayarlar > Saat ve dil > Dil bölümünden Türkçe ekleyin.")
    _motor = motor
    try:
        _motor_dili = motor.recognizer_language.language_tag
    except Exception:
        _motor_dili = "?"
    return motor


def dil() -> str:
    """Kullanılan OCR dili (ör. 'tr-TR'). OCR yoksa açıklama döner."""
    try:
        with _kilit:
            _apartman()
            _motor_al()
        return _motor_dili
    except OcrYok as e:
        return str(e)


async def _png_oku(png: bytes) -> str:
    from winrt.windows.graphics.imaging import BitmapDecoder, BitmapPixelFormat, SoftwareBitmap  # type: ignore
    from winrt.windows.storage.streams import DataWriter, InMemoryRandomAccessStream  # type: ignore

    akis = InMemoryRandomAccessStream()
    yazici = DataWriter(akis)
    yazici.write_bytes(png)
    await yazici.store_async()
    await yazici.flush_async()
    yazici.detach_stream()
    akis.seek(0)
    cozucu = await BitmapDecoder.create_async(akis)
    bmp = await cozucu.get_software_bitmap_async()
    if bmp.bitmap_pixel_format not in (BitmapPixelFormat.BGRA8, BitmapPixelFormat.GRAY8):
        bmp = SoftwareBitmap.convert(bmp, BitmapPixelFormat.BGRA8)
    sonuc = await _motor_al().recognize_async(bmp)
    return "\n".join(satir.text for satir in sonuc.lines)


def png_oku(png: bytes) -> str:
    with _kilit:
        _apartman()
        _motor_al()
        return asyncio.run(_png_oku(png))


def sayfa_oku(sayfa) -> str:
    """pymupdf sayfasını resme çevirip OCR ile okur."""
    import pymupdf
    olcek = OCR_DPI / 72
    # OCR motorunun en büyük resim boyutu 10000 piksel
    uzun = max(sayfa.rect.width, sayfa.rect.height) * olcek
    if uzun > 9500:
        olcek *= 9500 / uzun
    pix = sayfa.get_pixmap(matrix=pymupdf.Matrix(olcek, olcek), colorspace=pymupdf.csGRAY, alpha=False)
    return png_oku(pix.tobytes("png"))
