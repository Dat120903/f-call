@echo off
set VPS_IP=103.159.51.122
set VPS_USER=root
set SOURCE="c:\Users\thanh\F-Call\fcall-admin"
set DEST="c:\Users\thanh\F-Call\fcall-admin-deploy"

echo [1/6] Preparing Clean Build (Exclude node_modules)...
if exist %DEST% rmdir /s /q %DEST%
mkdir %DEST%
robocopy %SOURCE% %DEST% /E /XD node_modules .next .git /R:2 /W:1
:: Robocopy exit codes 0-7 are success
if %errorlevel% geq 8 (
    echo Robocopy Failed!
    exit /b %errorlevel%
)

echo [2/6] Verifying SSH...
ssh -o StrictHostKeyChecking=no %VPS_USER%@%VPS_IP% "echo Connected to VPS"
if %errorlevel% neq 0 (
    echo SSH Connection Failed!
    exit /b 1
)

echo [3/6] Uploading Code (This may take 1-2 minutes)...
scp -r %DEST% %VPS_USER%@%VPS_IP%:~/fcall-admin

echo [4/6] Installing Node.js & PM2...
ssh %VPS_USER%@%VPS_IP% "curl -fsSL https://deb.nodesource.com/setup_18.x | sudo -E bash - && apt-get install -y nodejs && npm install -g pm2"

echo [5/6] Building & Starting...
ssh %VPS_USER%@%VPS_IP% "cd ~/fcall-admin && npm install && npx prisma generate && npx prisma db push && npm run build && pm2 delete fcall-admin || true && pm2 start npm --name 'fcall-admin' -- start -- -p 3002 && pm2 save && pm2 startup"

echo [6/6] Opening Firewall...
ssh %VPS_USER%@%VPS_IP% "ufw allow 3002/tcp && ufw allow 22/tcp && ufw --force enable"

echo DEPLOYMENT COMPLETE!
