@echo off
chcp 65001 > nul
title EPU BANK - He Thong Giao Dich ATM (Java Swing GUI)
cd /d "%~dp0"
echo ===================================================
echo   KHOI DONG HE THONG ATM EPU (GIAO DIEN SWING)
echo ===================================================
java -Dfile.encoding=UTF-8 -cp bin com.epu.bank.app.MainApp
pause
