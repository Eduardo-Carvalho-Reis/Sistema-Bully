@echo off
cd /d "%~dp0.."
if exist out rmdir /s /q out
mkdir out
dir /s /b src\*.java > sources.txt
javac --release 17 -d out @sources.txt && echo Compilado em .\out
del sources.txt
