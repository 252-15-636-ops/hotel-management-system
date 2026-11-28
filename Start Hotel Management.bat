@echo off
rem Starts the local MySQL database (if it is not running) and then the Hotel Management app.
rem Double-click this file to open the app. Keep it in the project folder.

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

rem 2. Application: use the bundled Java 25 if present, otherwise the Java on PATH.
set "JAVA_EXE=javaw"
if exist "%JDK_HOME%\bin\javaw.exe" set "JAVA_EXE=%JDK_HOME%\bin\javaw.exe"

if not exist "%~dp0target\hotel-management-system-1.0.0.jar" (
    echo The app is not built yet. Run: mvn package
    pause
    exit /b 1
)
start "" "%JAVA_EXE%" -jar "%~dp0target\hotel-management-system-1.0.0.jar"
