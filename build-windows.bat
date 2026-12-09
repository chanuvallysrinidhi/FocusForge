@echo off
cd /d "%~dp0"
where mvn >nul 2>nul
if errorlevel 1 (echo Install Apache Maven and add its bin folder to PATH, then try again. & pause & exit /b 1)
call mvn clean package
if errorlevel 1 (pause & exit /b 1)
if not exist dist\windows\lib mkdir dist\windows\lib
copy /y target\focusforge-1.0.0.jar dist\focusforge.jar
xcopy /y /q target\lib\*.jar dist\windows\lib\
echo Build complete. Run run-windows.bat.
pause
