# PyInstaller ayar dosyası:  pyinstaller MdrHazirlayici.spec
from PyInstaller.utils.hooks import collect_data_files

datas = collect_data_files("rapidocr_onnxruntime") + [
    ("ikon.ico", "."),
    ("sablonlar/resmi/*.pdf", "sablonlar/resmi"),
    ("sablonlar/LiberationSans-Regular.ttf", "sablonlar"),
    ("sablonlar/LiberationSans-LISANS.txt", "sablonlar"),
]

a = Analysis(
    ["app.py"],
    datas=datas,
    hiddenimports=["asme", "cikar", "compress", "form_esleme", "form_katalog", "formlar", "kurallar", "model", "ocr",
                   "pdfmetin", "rapidocr_onnxruntime", "onnxruntime", "cv2", "pyclipper", "shapely", "yaml"],
    excludes=["matplotlib", "pandas", "scipy", "IPython", "notebook"],
)
pyz = PYZ(a.pure)
exe = EXE(
    pyz, a.scripts, a.binaries, a.datas, [],
    name="MdrHazirlayici",
    icon="ikon.ico",
    console=False,
    upx=False,
)
