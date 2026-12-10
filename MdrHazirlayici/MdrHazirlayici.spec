# PyInstaller ayar dosyası:  pyinstaller MdrHazirlayici.spec
datas = [
    ("ikon.ico", "."),
    ("sablonlar/U-1A.pdf", "sablonlar"),
    ("sablonlar/U-4.pdf", "sablonlar"),
    ("sablonlar/LiberationSans-Regular.ttf", "sablonlar"),
    ("sablonlar/LiberationSans-LISANS.txt", "sablonlar"),
]

a = Analysis(
    ["app.py"],
    datas=datas,
    hiddenimports=["asme", "cikar", "formlar", "kurallar", "model", "pdfmetin"],
    excludes=["matplotlib", "numpy", "PIL"],
)
pyz = PYZ(a.pure)
exe = EXE(
    pyz, a.scripts, a.binaries, a.datas, [],
    name="MdrHazirlayici",
    icon="ikon.ico",
    console=False,
    upx=False,
)
