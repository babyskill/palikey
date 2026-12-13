@echo off
setlocal
:: PaliKey TSF Text Service Unregistration Script
:: Requires Administrator privileges

echo ===================================================
echo  Unregistering PaliKey TSF Text Service (PaliKeyTSF.dll)
echo ===================================================

net session >nul 2>&1
if %errorLevel% neq 0 (
    echo [ERROR] Administrator permissions are required.
    echo Please right-click this batch script and select "Run as administrator".
    pause
    exit /b 1
)

set "INSTALL_DIR=%ProgramFiles%\PaliKey"
set "INSTALLED_DLL=%INSTALL_DIR%\PaliKeyTSF.dll"
set "LOCAL_DLL=%~dp0PaliKeyTSF.dll"

if exist "%INSTALLED_DLL%" (
    set "TARGET_DLL=%INSTALLED_DLL%"
) else if exist "%LOCAL_DLL%" (
    set "TARGET_DLL=%LOCAL_DLL%"
) else (
    echo [ERROR] PaliKeyTSF.dll not found in "%INSTALL_DIR%" or "%~dp0".
    pause
    exit /b 1
)

regsvr32.exe /u /s "%TARGET_DLL%"
if %errorLevel% equ 0 (
    echo [SUCCESS] PaliKeyTSF.dll unregistered successfully.
    if /I "%TARGET_DLL%"=="%INSTALLED_DLL%" (
        del /F /Q "%INSTALLED_DLL%" >nul 2>&1
        if exist "%INSTALLED_DLL%" (
            echo [INFO] "%INSTALLED_DLL%" is still in use by running applications.
            echo        Sign out and back in, then delete "%INSTALL_DIR%" manually.
        ) else (
            rmdir "%INSTALL_DIR%" >nul 2>&1
            echo [SUCCESS] Removed "%INSTALLED_DLL%".
        )
    )
) else (
    echo [ERROR] Failed to unregister "%TARGET_DLL%" (Error code: %errorLevel%).
    pause
    exit /b %errorLevel%
)

pause
endlocal
