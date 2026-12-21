@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0" || exit /b 1
where java >nul 2>&1 || (echo Java 21 required & exit /b 1)
if not exist "app\rss-reader.jar" (echo Missing app\rss-reader.jar & exit /b 1)
if not exist "submission-data\books.mv.db" (
 if exist "submission-data" (echo Partial DB exists, stopped & exit /b 1)
 call "%~dp0SETUP-WINDOWS.cmd"
 if errorlevel 1 exit /b 1
) else (
 rem Refresh only when the browser server is stopped; current DB rows survive network failure.
 java -jar "app\rss-reader.jar" --submission.action=sync-live
 if errorlevel 1 exit /b 1
)
echo.
echo Open http://127.0.0.1:18085/ in a browser.
echo Type STOP to exit gracefully.
java -jar "app\rss-reader.jar" --submission.action=view
exit /b %errorlevel%
