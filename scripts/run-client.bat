@echo off
REM Lance un client JavaFX. Relancer le script pour ouvrir un autre utilisateur.
REM Options : --host=localhost --port=1099 --broker=tcp://localhost:61616
setlocal
cd /d "%~dp0.."
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
"%JAVA%" -jar client\target\eventmaster-client.jar %*
