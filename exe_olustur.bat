@echo off
chcp 65001 >nul
cd /d "%~dp0"
title Kaynak Haritasi - EXE olusturma
where python >nul 2>nul
if errorlevel 1 (
  echo Python bulunamadi. https://www.python.org/downloads/ adresinden kurun
  echo Kurulumda "Add Python to PATH" kutusunu isaretleyin, sonra bu dosyayi tekrar calistirin.
  pause
  exit /b 1
)
echo [1/3] Derleme ortami hazirlaniyor...
if not exist .derleme python -m venv .derleme
.derleme\Scripts\python -m pip install --upgrade pip >nul
.derleme\Scripts\python -m pip install -r requirements.txt pyinstaller
if errorlevel 1 ( echo Kutuphaneler kurulamadi. Internet baglantisini kontrol edin. & pause & exit /b 1 )
echo [2/3] EXE olusturuluyor (birkac dakika surer)...
.derleme\Scripts\pyinstaller --noconfirm --clean KaynakHaritasi.spec
if errorlevel 1 ( echo EXE olusturulamadi. & pause & exit /b 1 )
echo [3/3] Tamam.
echo.
echo   Program:  %~dp0dist\KaynakHaritasi.exe
echo   Bu tek dosyayi istediginiz bilgisayara kopyalayabilirsiniz; Python gerekmez.
echo.
explorer dist
pause
