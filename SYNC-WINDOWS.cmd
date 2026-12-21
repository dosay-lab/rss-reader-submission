@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0" || exit /b 1
if not exist "submission-data\books.mv.db" (echo Run START-WINDOWS.cmd first & exit /b 1)
echo Stop the viewer before refreshing RSS.
java -jar "app\rss-reader.jar" --submission.action=sync-live
if errorlevel 1 exit /b 1
java -jar "app\rss-reader.jar" --submission.action=check
exit /b %errorlevel%
