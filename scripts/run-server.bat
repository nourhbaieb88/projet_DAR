@echo off
REM Demarre le serveur EventMaster (RMI Registry + broker JMS ActiveMQ embarque + base H2).
REM Prerequis : JDK 17+ dans le PATH (ou JAVA_HOME), projet compile : mvn -DskipTests package
setlocal
cd /d "%~dp0.."
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
"%JAVA%" -jar server\target\eventmaster-server.jar %*
