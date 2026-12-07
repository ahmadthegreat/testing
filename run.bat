@echo off
cd /d "%~dp0\backend"
if not exist out mkdir out
javac -d out *.java
if errorlevel 1 (
  echo Compilation failed.
  pause
  exit /b 1
)
java -cp out Main
pause
