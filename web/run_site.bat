@echo off
cd /d "%~dp0"

where npm >nul 2>nul
if errorlevel 1 goto no_npm

if not exist "node_modules" (
    echo Installing dependencies...
    call npm install
    if errorlevel 1 goto install_failed
)

echo Starting server: http://localhost:3000
echo Press Ctrl+C to stop
echo.
call npm start
echo.
echo Server stopped.
pause
exit /b 0

:no_npm
echo npm not found. Install Node.js from https://nodejs.org
echo.
pause
exit /b 1

:install_failed
echo Failed to install dependencies.
echo.
pause
exit /b 1
