@echo off
setlocal
cd /d "%~dp0"
if exist "%USERPROFILE%\.cargo\bin\cargo.exe" set "PATH=%USERPROFILE%\.cargo\bin;%PATH%"
call npm run tauri build
if errorlevel 1 exit /b %errorlevel%
copy /Y "src-tauri\target\release\eclipe-client.exe" "src-tauri\target\release\EclipeClient.exe" >nul
if errorlevel 1 exit /b %errorlevel%
set "ECLIPE_BUILD_VERSION="
for /f "delims=" %%V in ('node -p "require('./src-tauri/tauri.conf.json').version"') do set "ECLIPE_BUILD_VERSION=%%V"
if not defined ECLIPE_BUILD_VERSION exit /b 1
copy /Y "src-tauri\target\release\bundle\nsis\Eclipe Client_%ECLIPE_BUILD_VERSION%_x64-setup.exe" "src-tauri\target\release\bundle\nsis\EclipeClient-Setup.exe" >nul
if errorlevel 1 exit /b %errorlevel%
