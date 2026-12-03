@echo off
chcp 65001 > nul
title EPU BANK - He Thong ATM Mo Phong (Console Mode)
cd /d "%~dp0"
echo ===================================================
echo   KHOI DONG HE THONG ATM EPU (CONSOLE MODE)
echo ===================================================
java -Dfile.encoding=UTF-8 -cp bin com.epu.bank.app.ATMConsoleApp
pause
