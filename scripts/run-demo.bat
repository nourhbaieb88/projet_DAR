@echo off
REM Scenario de demonstration automatique (4 fenetres : admin, Alice, Bob, Carol).
REM Le serveur doit tourner sur une base vierge :  scripts\run-server.bat --db .\data\demo
setlocal
cd /d "%~dp0.."
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
"%JAVA%" -jar client\target\eventmaster-client.jar --demo %*
