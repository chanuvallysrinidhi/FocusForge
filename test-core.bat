@echo off
setlocal
set "FF_DB_URL="
cd /d "%~dp0"
if not exist build\test mkdir build\test
javac --release 17 -d build\test src\main\java\com\focusforge\Model.java src\main\java\com\focusforge\Planner.java src\main\java\com\focusforge\Store.java src\test\java\com\focusforge\CoreTest.java
if errorlevel 1 (pause & exit /b 1)
java -ea -cp build\test com.focusforge.CoreTest
pause
