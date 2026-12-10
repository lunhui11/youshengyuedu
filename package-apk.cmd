@echo off
setlocal
call "%~dp0build-ascii.cmd" --no-daemon assembleDebug
if errorlevel 1 exit /b %ERRORLEVEL%
if not exist "%~dp0outputs" mkdir "%~dp0outputs"
copy /y "%~dp0app\build\outputs\apk\debug\app-debug.apk" "%~dp0outputs\voicebook-debug.apk" >nul
echo.
echo APK: %~dp0outputs\voicebook-debug.apk
exit /b 0
