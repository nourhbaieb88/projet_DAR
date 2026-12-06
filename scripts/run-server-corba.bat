@echo off
REM Serveur EventMaster avec la facade CORBA/IIOP (port 2809). IOR ecrit dans corba\run\eventmaster.ior
REM Usage : scripts\run-server-corba.bat [adresse annoncee dans l'IOR, defaut 127.0.0.1]
setlocal
cd /d "%~dp0.."
set "HOST=%~1"
if "%HOST%"=="" set "HOST=127.0.0.1"
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
"%JAVA%" -jar server\target\eventmaster-server.jar --corba-port 2809 --corba-host %HOST% --corba-ior corba\run\eventmaster.ior
