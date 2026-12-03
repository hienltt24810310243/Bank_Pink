@echo off
chcp 65001 > nul
title EPU BANK - Trung Tam Giam Sat Mang Luoi ATM (NOC Dashboard)
cd /d "%~dp0"
echo ==========================================================
echo   KHOI DONG TRUNG TAM GIAM SAT MANG LUOI ATM EPU (NOC)
echo ==========================================================
java -Dfile.encoding=UTF-8 -cp bin com.epu.bank.ui.NOCServerDashboardFrame
pause
