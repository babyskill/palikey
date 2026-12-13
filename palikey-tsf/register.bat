@echo off
setlocal
:: PaliKey TSF Text Service Registration Script
:: Requires Administrator privileges
:: Installs PaliKeyTSF.dll into %ProgramFiles%\PaliKey\ with admin-only write ACLs before registration.

echo ===================================================
echo  Registering PaliKey TSF Text Service (PaliKeyTSF.dll)
echo ===================================================

net session >nul 2>&1
if %errorLevel% neq 0 (
    echo [ERROR] Administrator permissions are required.
    echo Please right-click this batch script and select "Run as administrator".
    pause
    exit /b 1
)

set "SOURCE_DLL=%~dp0PaliKeyTSF.dll"
set "INSTALL_DIR=%ProgramFiles%\PaliKey"
set "TARGET_DLL=%INSTALL_DIR%\PaliKeyTSF.dll"

if not exist "%SOURCE_DLL%" (
    echo [ERROR] Source DLL not found: "%SOURCE_DLL%"
    echo Make sure PaliKeyTSF.dll is in the same folder as register.bat.
    pause
    exit /b 1
)

if not exist "%INSTALL_DIR%" (
    mkdir "%INSTALL_DIR%"
    if errorlevel 1 (
        echo [ERROR] Failed to create install directory: "%INSTALL_DIR%"
        pause
        exit /b 1
    )
)

for %%F in ("%SOURCE_DLL%") do set "SOURCE_FULL=%%~fF"
for %%F in ("%TARGET_DLL%") do set "TARGET_FULL=%%~fF"

if /I not "%SOURCE_FULL%"=="%TARGET_FULL%" (
    copy /Y "%SOURCE_DLL%" "%TARGET_DLL%" >nul
    if errorlevel 1 (
        echo [ERROR] Failed to copy PaliKeyTSF.dll to "%TARGET_DLL%".
        echo If an older version is currently loaded, run unregister.bat, sign out and back in, then retry.
        pause
        exit /b 1
    )
)

:: Enforce admin-only write ACL (SYSTEM & Administrators: Full; Users & All Application Packages: Read/Execute)
icacls "%INSTALL_DIR%" /inheritance:r /grant:r "*S-1-5-18:(OI)(CI)F" "*S-1-5-32-544:(OI)(CI)F" "*S-1-5-32-545:(OI)(CI)RX" "*S-1-15-2-1:(OI)(CI)RX" >nul
if %errorLevel% neq 0 (
    echo [ERROR] Failed to set secure ACL on "%INSTALL_DIR%".
    pause
    exit /b 1
)
icacls "%TARGET_DLL%" /reset >nul
if %errorLevel% neq 0 (
    echo [ERROR] Failed to apply inherited ACL on "%TARGET_DLL%".
    pause
    exit /b 1
)

regsvr32.exe /s "%TARGET_DLL%"
if %errorLevel% equ 0 (
    echo [SUCCESS] PaliKeyTSF.dll installed to "%TARGET_DLL%" and registered successfully!
    echo PaliKey (Pāḷi) is now active in Windows Language / Input Settings (Win + Space).
) else (
    echo [ERROR] Failed to register "%TARGET_DLL%" (Error code: %errorLevel%).
    pause
    exit /b %errorLevel%
)

pause
endlocal
