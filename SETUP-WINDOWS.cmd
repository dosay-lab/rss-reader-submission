@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0" || exit /b 1
where java >nul 2>&1 || (echo Java 21 required & exit /b 1)
if not exist "app\rss-reader.jar" (echo Missing app\rss-reader.jar & exit /b 1)
if exist "submission-data" (echo Existing submission-data, refuse overwrite & exit /b 1)
if exist "integrated-data" (echo Existing integrated-data, refuse overwrite & exit /b 1)
java -jar "app\rss-reader.jar" --submission.action=init
if errorlevel 1 exit /b 1
java -jar "app\rss-reader.jar" --submission.action=import-self
if errorlevel 1 exit /b 1
rem Official live RSS fetch: no bundled third-party XML or private review files.
java -jar "app\rss-reader.jar" --submission.action=sync-live
if errorlevel 1 exit /b 1
java -jar "app\rss-reader.jar" --submission.action=check
exit /b %errorlevel%
