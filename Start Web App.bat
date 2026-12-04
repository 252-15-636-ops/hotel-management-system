@echo off
rem Starts the local MySQL database (if it is not running) and the web app (customer and admin login).
rem Then open http://localhost:8080 in your browser.

set "MYSQL_HOME=%USERPROFILE%\tools\mysql"
set "MYSQL_DATA=%USERPROFILE%\tools\mysql-data"
set "JDK_HOME=%USERPROFILE%\tools\jdk25\jdk-25.0.5.1+2"

rem 1. Database: start MySQL if it is not already running.
tasklist /fi "imagename eq mysqld.exe" | find /i "mysqld.exe" >nul
if errorlevel 1 (
    if exist "%MYSQL_HOME%\bin\mysqld.exe" (
        echo Starting the database...
        start "" /min "%MYSQL_HOME%\bin\mysqld.exe" --basedir="%MYSQL_HOME%" --datadir="%MYSQL_DATA%" --port=3306 --bind-address=127.0.0.1 --mysqlx=OFF
        timeout /t 8 /nobreak >nul
    ) else (
        echo MySQL was not found in %MYSQL_HOME%. Start your MySQL server first.
        pause
    )
)

rem 2. Web app: use the bundled Java 25 if present, otherwise the Java on PATH.
set "JAVA_EXE=java"
if exist "%JDK_HOME%\bin\java.exe" set "JAVA_EXE=%JDK_HOME%\bin\java.exe"

if not exist "%~dp0hotel-web\target\hotel-web-1.0.0.jar" (
    echo The web app is not built yet. Run: mvn -f hotel-web package
    pause
    exit /b 1
)
echo Web app starting. Keep this window open, then open http://localhost:8080
start "Hotel Management Web" /min "%JAVA_EXE%" -jar "%~dp0hotel-web\target\hotel-web-1.0.0.jar"
timeout /t 25 /nobreak >nul
start "" "http://localhost:8080/"
