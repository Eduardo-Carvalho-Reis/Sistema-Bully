@echo off
REM Uso: scripts\run.bat config\maquinaN.properties
cd /d "%~dp0.."
java -cp out bully.Main %1
