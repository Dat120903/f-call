@echo off
setlocal enabledelayedexpansion

:: Fast Deploy - Upload changed files only and restart PM2 (NO rebuild)
:: Usage: fast_deploy.bat [file_path]
:: Example: fast_deploy.bat fcall-admin/app/api/customers/route.ts

set VPS_USER=root
set VPS_IP=103.98.151.188
set VPS_APP_DIR=/root/fcall-admin

if "%~1"=="" (
    echo Usage: fast_deploy.bat [local_file_path]
    echo Example: fast_deploy.bat fcall-admin/app/api/customers/route.ts
    exit /b 1
)

set LOCAL_FILE=%~1
set "REMOTE_FILE_TEMP=%LOCAL_FILE:fcall-admin/=% "
set "REMOTE_FILE_TEMP=%REMOTE_FILE_TEMP:\=/%"
set "REMOTE_FILE_TEMP=%REMOTE_FILE_TEMP:fcall-admin/=% "
set REMOTE_FILE=%VPS_APP_DIR%/%REMOTE_FILE_TEMP: =%

echo.
echo === FAST DEPLOY ===
echo File: %LOCAL_FILE%
echo Remote: %REMOTE_FILE%
echo.

:: 1. Upload file
echo [1/2] Uploading file...
scp "%LOCAL_FILE%" %VPS_USER%@%VPS_IP%:%REMOTE_FILE%
if errorlevel 1 (
    echo ERROR: Upload failed!
    exit /b 1
)

:: 2. Restart PM2 (no build needed for runtime changes)
echo [2/2] Restarting PM2...
ssh %VPS_USER%@%VPS_IP% "pm2 restart fcall-admin"

echo.
echo === DONE! (No rebuild - ~10 seconds) ===
echo.
echo NOTE: If you changed TypeScript types or added new files,
echo       use full_deploy.bat instead for a proper rebuild.
