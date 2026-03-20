@echo off
setlocal enabledelayedexpansion

REM Builds signed release APK and picks non-"unsigned" artifact.
REM Expected output: app/build/outputs/apk/release/app-release*.apk

set "ROOT_DIR=%~dp0"
set "APK_DIR=%ROOT_DIR%app\build\outputs\apk\release"
set "RELEASES_DIR=%ROOT_DIR%releases"
REM Timestamp in format yyyyMMdd_HHmmss (avoid for /f tokenization issues)
set "TS_FILE=%TEMP%\books_app_ts.txt"
powershell -NoProfile -Command "Get-Date -Format yyyyMMdd_HHmmss" > "%TS_FILE%"
set /p TS=<"%TS_FILE%"
del "%TS_FILE%" >nul 2>&1
set "RELEASE_DIR=%RELEASES_DIR%\%TS%"
set "SIGNED_OUT=%RELEASE_DIR%\app-release-signed.apk"

if not exist "%ROOT_DIR%keystore.properties" (
  echo [ERROR] keystore.properties not found in "%ROOT_DIR%".
  echo         Put your keystore config there, then run this script again.
  exit /b 1
)

if not exist "%ROOT_DIR%gradlew.bat" (
  echo [ERROR] gradlew.bat not found in "%ROOT_DIR%".
  exit /b 1
)

REM Validate keystore file exists (storeFile=... in keystore.properties may point to a missing file).
set "STORE_FILE="
for /f %%A in ('powershell -NoProfile -Command "$line=(Select-String -LiteralPath \"%ROOT_DIR%keystore.properties\" -Pattern \"^storeFile=\").Line | Select-Object -First 1; if($line){ $sf=$line.Split('=')[1].Trim(); $sf=$sf -replace '\\\\','\'; $sf }"') do set "STORE_FILE=%%A"
if not "%STORE_FILE%"=="" (
  if not exist "%STORE_FILE%" (
    echo [ERROR] keystore file not found: "%STORE_FILE%"
    echo         Fix storeFile=... in "%ROOT_DIR%keystore.properties".
    exit /b 4
  )
) else (
  echo [WARN] storeFile not found in "%ROOT_DIR%keystore.properties".
)

echo Building signed release APK...
call "%ROOT_DIR%gradlew.bat" :app:clean :app:assembleRelease
if errorlevel 1 (
  echo [ERROR] assembleRelease failed with exit code !errorlevel!
  exit /b !errorlevel!
)

if not exist "%APK_DIR%" (
  echo [ERROR] APK output directory not found: "%APK_DIR%"
  exit /b 2
)

echo APK_DIR="%APK_DIR%"
echo.
echo APK artifacts in output folder:
dir /b "%APK_DIR%\app-release*.apk"

echo.
echo Copying signed APK to:
echo !SIGNED_OUT!

powershell -NoProfile -Command "$apkDir='%APK_DIR%'; $out='%SIGNED_OUT%'; $outDir=Split-Path -Parent $out; $signed=Get-ChildItem -LiteralPath $apkDir -Filter 'app-release*.apk' | Where-Object { $_.Name -notmatch 'unsigned' } | Select-Object -First 1; if(-not $signed){ throw 'Signed APK not found in output folder' }; if(-not (Test-Path -LiteralPath $outDir)){ New-Item -ItemType Directory -Path $outDir | Out-Null }; Copy-Item -LiteralPath $signed.FullName -Destination $out -Force | Out-Null; Write-Host 'Copied:' $out"
if errorlevel 1 exit /b 5

echo Done.

REM Open APK output folder
start "" "%APK_DIR%"
exit /b 0

set "SIGNED_APK="
for /f %%A in ('powershell -NoProfile -Command "$files=Get-ChildItem -LiteralPath \"%APK_DIR%\" -Filter \"app-release*.apk\"; $signed=$files | Where-Object { $_.Name -notmatch \"unsigned\" } | Select-Object -First 1; if($signed){ $signed.FullName }"') do set "SIGNED_APK=%%A"

if "!SIGNED_APK!"=="" (
  echo [ERROR] Signed APK not found (non-"unsigned" artifact).
  echo SIGNED_APK is empty.
  echo Existing artifacts in "%APK_DIR%":
  dir "%APK_DIR%\app-release*.apk"
  exit /b 3
)

echo.
echo Signed APK found:
echo !SIGNED_APK!

echo Copying to:
echo !SIGNED_OUT!
if not exist "%RELEASE_DIR%" (
  mkdir "%RELEASE_DIR%"
)
copy /Y "!SIGNED_APK!" "!SIGNED_OUT!" >nul

echo Done.

REM Open APK output folder
start "" "%APK_DIR%"
exit /b 0

