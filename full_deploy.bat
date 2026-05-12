@echo off
setlocal enabledelayedexpansion

:: Full Deploy - Build on VPS and restart (for major changes)
:: Takes 2-3 minutes but ensures everything is rebuilt

set VPS_USER=root
set VPS_IP=103.98.151.188
set VPS_APP_DIR=/root/fcall-admin

echo.
echo === FULL DEPLOY (with rebuild) ===
echo This will take 2-3 minutes...
echo.

:: 1. Sync all source files
echo [1/3] Syncing source files...
scp -r fcall-admin/app %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp -r fcall-admin/components %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp -r fcall-admin/lib %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp -r fcall-admin/hooks %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp fcall-admin/middleware.ts %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp fcall-admin/next.config.ts %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp fcall-admin/tsconfig.json %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp fcall-admin/components.json %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/
scp fcall-admin/prisma/schema.prisma %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/prisma/
scp fcall-admin/package.json %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/

echo [1.1/3] Syncing public assets (Clean Deployment)...
:: We sync only specific file types to avoid junk recordings and nested folders
scp fcall-admin/public/*.svg %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/public/
scp fcall-admin/public/*.json %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/public/
scp fcall-admin\public\FCall_Modulev1.zip %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/public/
scp fcall-admin\public\fcall.apk %VPS_USER%@%VPS_IP%:%VPS_APP_DIR%/public/
:: SUCCESS: junk uploads and old records are now skipped.

:: 2. Build on VPS
echo [2/3] Building on VPS...
ssh %VPS_USER%@%VPS_IP% "cd %VPS_APP_DIR% && npm run build"

:: 3. Restart PM2
echo [3/3] Restarting PM2...
ssh %VPS_USER%@%VPS_IP% "pm2 restart fcall-admin"

echo.
echo === DONE! (Full rebuild complete) ===
