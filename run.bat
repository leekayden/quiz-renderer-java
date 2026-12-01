@echo off
setlocal

cd /d "%~dp0"
call "%~dp0gradlew.bat" run
set "EXIT_CODE=%ERRORLEVEL%"

if not "%EXIT_CODE%"=="0" (
    echo.
    echo Application exited with error code %EXIT_CODE%.
    pause
)

exit /b %EXIT_CODE%
