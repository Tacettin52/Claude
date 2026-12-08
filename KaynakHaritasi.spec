# PyInstaller ayar dosyası:  pyinstaller KaynakHaritasi.spec
a = Analysis(
    ["app.py"],
    datas=[("templates", "templates"), ("static", "static")],
    hiddenimports=["webview", "makine", "bom", "kontrol", "yerlesim", "tespit", "cikti", "sablonlar"],
    excludes=["tkinter", "matplotlib", "numpy", "PIL"],
)
pyz = PYZ(a.pure)
exe = EXE(
    pyz, a.scripts, a.binaries, a.datas, [],
    name="KaynakHaritasi",
    icon="ikon.ico",  # masaüstü / görev çubuğu simgesi
    console=False,  # kendi penceresinde açılır; siyah komut penceresi yok
    upx=False,
)
