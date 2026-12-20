@echo off
REM Installs MoneyLog.apk on the phone over USB (ADB), which Play Protect does not block.
REM The same APK works for everyone: a new phone starts blank, an update keeps the data.
REM Phone: Settings > About phone > Software information > tap "Build number" 7 times,
REM then Settings > Developer options > turn on "USB debugging". Plug in the cable and allow the laptop.
cd /d "%~dp0"
set "APK=MoneyLog.apk"
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" goto noadb
if not exist "%APK%" goto noapk
echo Using %ADB%
echo Installing %APK%
"%ADB%" start-server
echo.
echo Phones connected:
"%ADB%" devices
echo If the phone shows "unauthorized", unlock it and tap Allow on the USB debugging prompt, then run this again.
echo.
"%ADB%" install -r --user 0 "%APK%"
echo.
echo Removing any copy in a second space on the phone - Dual Messenger, Secure Folder, work profile...
for /f "tokens=2 delims={:" %%u in ('"%ADB%" shell pm list users ^| findstr /c:"UserInfo{"') do (
  if not "%%u"=="0" "%ADB%" shell pm uninstall --user %%u com.moneylog.app >nul 2>&1
)
echo.
echo If it says Success, open MoneyLog on the phone.
pause
exit /b 0
:noadb
echo Could not find adb.exe. Tell Claude where your adb folder is.
pause
exit /b 1
:noapk
echo %APK% is missing. Run build.ps1 first.
pause
exit /b 1
