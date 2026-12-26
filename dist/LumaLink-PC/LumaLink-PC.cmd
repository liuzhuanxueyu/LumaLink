@echo off
setlocal
set "HERE=%~dp0"
set "NODE_EXE=node"
where node >nul 2>nul
if not errorlevel 1 goto run
if exist "D:\nodejs\node.exe" set "NODE_EXE=D:\nodejs\node.exe"
if exist "D:\nodejs\node.exe" goto run
echo.
echo [LumaLink] Node.js not found. Please install Node.js 16+ from https://nodejs.org/
echo Then double-click this file again.
echo.
pause
exit /b 1
:run
"%NODE_EXE%" "%HERE%server.js" %*
if errorlevel 1 pause
endlocal