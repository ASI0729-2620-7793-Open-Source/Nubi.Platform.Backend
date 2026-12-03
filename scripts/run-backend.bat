@echo off
rem Arranca el backend de Nubi como proceso independiente de la terminal.
rem   - Perfil "render": H2 en memoria con la cuenta demo.
rem   - Lee config\application.properties (credenciales de Brevo/PayPal/Gotenberg).
rem Log fijo para poder leerlo desde cualquier sesion.
rem Uso:  scripts\run-backend.bat
set "APPDIR=%~dp0.."
cd /d "%APPDIR%"
set "LOGFILE=%APPDIR%\target\nubi-backend.log"
if not exist "target\Nubi-sprintbootdevelop-0.0.1-SNAPSHOT.jar" (
  call mvn package -DskipTests
)
java -jar "target\Nubi-sprintbootdevelop-0.0.1-SNAPSHOT.jar" --spring.profiles.active=render > "%LOGFILE%" 2>&1
