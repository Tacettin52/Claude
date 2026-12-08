@echo off
chcp 65001 >nul
cd /d "%~dp0"
title Kaynak Haritasi Programi
where python >nul 2>nul
if errorlevel 1 (
  echo Python bulunamadi. https://www.python.org/downloads/ adresinden kurun
  echo Kurulumda "Add Python to PATH" kutusunu isaretlemeyi unutmayin.
  pause
  exit /b 1
)
if not exist .venv (
  echo Ilk calistirma: gerekli kutuphaneler kuruluyor, bir kac dakika surebilir...
  python -m venv .venv
  .venv\Scripts\python -m pip install --upgrade pip >nul
  .venv\Scripts\python -m pip install -r requirements.txt
)
.venv\Scripts\python app.py
pause
