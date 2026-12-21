@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0" || exit /b 1
java -jar "app\rss-reader.jar" --submission.action=check
exit /b %errorlevel%
