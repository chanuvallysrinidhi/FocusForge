@echo off
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (echo Java was not found. Install JDK 17 or newer or fix PATH. & pause & exit /b 1)
if not exist dist\focusforge.jar (echo Packaged application missing. Run build-windows.bat first. & pause & exit /b 1)
java --module-path "dist\windows\lib" --add-modules javafx.controls -cp "dist\focusforge.jar;dist\windows\lib\*" com.focusforge.Launcher
if errorlevel 1 echo FocusForge could not start. Read the error above.
pause
