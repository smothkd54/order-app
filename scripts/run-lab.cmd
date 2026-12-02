@echo off
setlocal EnableExtensions
rem ---------------------------------------------------------------
rem  Shared launcher for every laboratory.
rem    %1  Gradle task to run (run, lab2, ...)
rem    %2  Window title / banner
rem  No Docker, no elevation: PostgreSQL is the native Windows service.
rem ---------------------------------------------------------------
set "LAB_TASK=%~1"
set "LAB_TITLE=%~2"
if "%LAB_TASK%"=="" goto :usage

title %LAB_TITLE%
cd /d "%~dp0.."

echo ============================================================
echo    %LAB_TITLE%
echo ============================================================
echo.

set "PGBIN=C:\Program Files\PostgreSQL\14\bin"
where pg_isready >nul 2>nul
if errorlevel 1 (
    rem A freshly created process may not have the updated user PATH yet.
    if exist "%PGBIN%\pg_isready.exe" (
        set "PATH=%PGBIN%;%PATH%"
    ) else (
        goto :no_psql
    )
)

echo [1/3] Checking PostgreSQL on localhost:5434 ...
pg_isready -h localhost -p 5434 >nul 2>nul
if errorlevel 1 goto :db_down
echo       Server is accepting connections.
echo.

echo [2/3] Checking credentials ...
if not defined DB_PASSWORD (
    rem setx only reaches processes started afterwards; read the user environment
    rem directly so a double-click works even if Explorer cached the old block.
    for /f "tokens=2,*" %%A in ('reg query HKCU\Environment /v DB_PASSWORD 2^>nul ^| findstr /i DB_PASSWORD') do set "DB_PASSWORD=%%B"
)
if not defined DB_PASSWORD goto :no_password
echo       DB_PASSWORD is set.
echo.

echo [3/3] Running task "%LAB_TASK%" ...
echo       The first run can take a few minutes.
echo.
call gradlew.bat %LAB_TASK% --console=plain --quiet
if errorlevel 1 goto :app_failed

echo.
echo ============================================================
echo    SUCCESS
echo    The output above is the proof of work.
echo ============================================================
echo.
pause
exit /b 0

:no_psql
echo.
echo [ERROR] pg_isready was not found on PATH.
echo         Add this folder to PATH, then open a new window:
echo             C:\Program Files\PostgreSQL\14\bin
goto :end

:db_down
echo.
echo [ERROR] PostgreSQL is not accepting connections on localhost:5434.
echo         Start the Windows service from an Administrator terminal:
echo             Start-Service postgresql-x64-14
echo         then run this file again.
goto :end

:no_password
echo.
echo [ERROR] DB_PASSWORD is not set for this user.
echo         Set it once, then open a new window:
echo             setx DB_PASSWORD ^<the gigaide password^>
goto :end

:app_failed
echo.
echo [ERROR] The app did not finish successfully. The reason is printed above.
echo         Most common fixes: service not running, wrong DB_PASSWORD.
goto :end

:usage
echo usage: run-lab.cmd ^<gradle-task^> ^<title^>
goto :end

:end
echo.
pause
exit /b 1
