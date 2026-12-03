@echo off
chcp 65001 > nul
title Biên Dịch Dự Án Java ATM EPU
cd /d "%~dp0"
echo ===================================================
echo   BIÊN DỊCH DỰ ÁN JAVA ATM EPU
echo ===================================================
if not exist bin mkdir bin
powershell -Command "javac -d bin -encoding UTF-8 (Get-ChildItem -Recurse -Filter *.java -Path src).FullName"
if %ERRORLEVEL% EQU 0 (
    echo [THÀNH CÔNG] Dự án đã được biên dịch thành công 100%% vào thư mục bin!
) else (
    echo [LỖI] Quá trình biên dịch gặp lỗi. Vui lòng kiểm tra lại.
)
pause
