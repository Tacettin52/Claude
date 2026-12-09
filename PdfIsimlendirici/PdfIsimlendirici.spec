# PyInstaller ayar dosyası:  pyinstaller PdfIsimlendirici.spec
from PyInstaller.utils.hooks import collect_all

datas, binaries, hiddenimports = [("ikon.ico", ".")], [], ["motor", "ocr"]
d, b, h = collect_all("winrt")  # Windows'un yerleşik OCR'ına erişim
datas += d; binaries += b; hiddenimports += h

a = Analysis(
    ["app.py"],
    datas=datas,
    binaries=binaries,
    hiddenimports=hiddenimports,
    excludes=["matplotlib", "numpy", "PIL"],
)
pyz = PYZ(a.pure)
exe = EXE(
    pyz, a.scripts, a.binaries, a.datas, [],
    name="PdfIsimlendirici",
    icon="ikon.ico",
    console=False,
    upx=False,
)
