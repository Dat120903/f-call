@echo off
set VPS_IP=103.159.51.122
set VPS_USER=root
set LOCAL_ROOT=c:\Users\thanh\F-Call\fcall-admin
set BUILD_DIR=c:\Users\thanh\F-Call\fcall-admin\.next

echo [1/5] Building Locally (Using your PC power)...
cd /d %LOCAL_ROOT%
call npm install
call npx prisma generate
call npm run build

if %errorlevel% neq 0 (
    echo BUILD FAILED! Please check local errors.
    exit /b %errorlevel%
)

echo [2/5] Cleaning VPS Old Files...
ssh %VPS_USER%@%VPS_IP% "rm -rf ~/fcall-admin/.next"

echo [3/5] Uploading Build Artifacts (.next folder)...
:: Using tar for faster upload of many small files if available, else scp recursive
scp -r "%BUILD_DIR%" %VPS_USER%@%VPS_IP%:~/fcall-admin/.next
scp "%LOCAL_ROOT%\package.json" %VPS_USER%@%VPS_IP%:~/fcall-admin/
scp "%LOCAL_ROOT%\package-lock.json" %VPS_USER%@%VPS_IP%:~/fcall-admin/
scp "%LOCAL_ROOT%\next.config.js" %VPS_USER%@%VPS_IP%:~/fcall-admin/
scp -r "%LOCAL_ROOT%\public" %VPS_USER%@%VPS_IP%:~/fcall-admin/public
scp -r "%LOCAL_ROOT%\prisma" %VPS_USER%@%VPS_IP%:~/fcall-admin/prisma

echo [4/5] Install Production Deps on VPS...
ssh %VPS_USER%@%VPS_IP% "cd ~/fcall-admin && npm install --production && npx prisma generate"

echo [5/5] Restarting PM2...
ssh %VPS_USER%@%VPS_IP% "cd ~/fcall-admin && pm2 delete fcall-admin || true && pm2 start npm --name 'fcall-admin' -- start -- -p 3002 && pm2 save"

echo DEPLOYMENT FIX COMPLETE!
exit /b 0
