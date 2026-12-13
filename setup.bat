@echo off
cd /d "%~dp0"
where node >nul 2>nul || (echo Install Node.js 22 LTS or newer. & exit /b 1)
if exist "%USERPROFILE%\.cargo\bin\cargo.exe" set "PATH=%USERPROFILE%\.cargo\bin;%PATH%"
where cargo >nul 2>nul || (echo Install stable Rust for x86_64-pc-windows-msvc from rustup.rs. & exit /b 1)
call npm ci
exit /b %errorlevel%
