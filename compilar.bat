@echo off
rem Requer JDK 9 ou superior
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\web
copy web\* build\web >nul
javac --release 8 -encoding UTF-8 -d build src\br\com\itsingular\propostas\*.java
if errorlevel 1 goto fim
jar cfe leitor-propostas.jar br.com.itsingular.propostas.Main -C build .
if errorlevel 1 goto fim
rmdir /s /q build
echo Gerado: leitor-propostas.jar
:fim
pause
