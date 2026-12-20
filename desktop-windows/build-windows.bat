@echo off
setlocal
cd /d "%~dp0"

echo ==================================================
echo  ExamPulse AI - Windows EXE Builder
echo ==================================================

where node >nul 2>nul
if errorlevel 1 (
  echo [ERROR] Node.js is not installed.
  echo Download Node.js LTS from https://nodejs.org/ and run this script again.
  pause
  exit /b 1
)

echo [1/2] Installing dependencies...
call npm install
if errorlevel 1 (
  echo [ERROR] npm install failed.
  pause
  exit /b 1
)

echo [2/2] Building Windows installer and portable EXE...
call npm run dist:win
if errorlevel 1 (
  echo [ERROR] electron-builder failed.
  pause
  exit /b 1
)

echo.
echo [SUCCESS] Build complete! Your .exe files are ready in:
echo   %CD%\dist\ExamPulse-AI-Setup.exe
echo   %CD%\dist\ExamPulse-AI-Portable.exe
echo.
pause
