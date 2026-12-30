@echo off
chcp 65001 >nul
title Leitor de Propostas
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java nao encontrado. Instale o Java 8 ou superior e tente de novo.
  pause
  exit /b 1
)
java -jar leitor-propostas.jar
pause
