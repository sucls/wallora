@echo off
rem Wallora 局域网备用网关（无需管理员）：17088 端口按 /wallora/ 前缀反代到本机后端 17080，并分发安卓更新包。
rem 用法：wallora-lan-gateway.cmd [start^|stop^|status]
setlocal
set "NGINX_DIR=D:\devtools\nginx-1.13.6"
set "NGINX_EXE=%NGINX_DIR%\nginx.exe"
set "PREFIX=D:/devtools/nginx-1.13.6/"
set "CONF=conf/wallora-lan.conf"

if /i "%1"=="stop" (
  cd /d "%NGINX_DIR%"
  "%NGINX_EXE%" -p "%PREFIX%" -c "%CONF%" -s quit
  echo Wallora LAN gateway stopped.
  exit /b 0
)
if /i "%1"=="status" (
  netstat -ano | findstr ":17088 " | findstr LISTENING
  exit /b 0
)

cd /d "%NGINX_DIR%"
start "" "%NGINX_EXE%" -p "%PREFIX%" -c "%CONF%"
echo Wallora LAN gateway starting on http://^<PC-IP^>:17088/wallora ...
