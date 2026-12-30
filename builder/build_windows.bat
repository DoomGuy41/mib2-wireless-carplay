@echo off
rem Mib2WCP builder for Windows: double-click. It asks for the firmware folder and does the rest.
setlocal
cd /d "%~dp0"
set "PY="
py -3 -c "import sys;sys.exit(sys.version_info<(3,8))" >nul 2>nul && set "PY=py -3"
if defined PY goto go
python -c "import sys;sys.exit(sys.version_info<(3,8))" >nul 2>nul && set "PY=python"
if defined PY goto go
echo Python 3 is missing on this computer. Windows will now install it (python.org, through winget).
pause
winget install -e --id Python.Python.3.12 --scope user --accept-source-agreements --accept-package-agreements
if not exist "%LocalAppData%\Programs\Python\Python312\python.exe" goto nopy
set PY="%LocalAppData%\Programs\Python\Python312\python.exe"
:go
%PY% mib2wcp.py %*
if errorlevel 1 goto end
if exist "%~dp0out" explorer "%~dp0out"
goto end
:nopy
echo Python could not be installed. Install Python 3 from https://www.python.org/downloads/ and start this file again.
:end
pause
