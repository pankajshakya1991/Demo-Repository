@echo off
setlocal
cd /d "%~dp0"
if not exist .venv (
  py -3.11 -m venv .venv
  if errorlevel 1 (
    echo Python 3.11 was not found. Install Python 3.11 and try again.
    pause
    exit /b 1
  )
)
call .venv\Scripts\activate.bat
python -m pip install --upgrade pip
pip install -r requirements.txt
echo.
echo Starting JAADU PC Brain on this PC only (127.0.0.1).
echo Open http://127.0.0.1:8765/api/health to check status.
python -m uvicorn server:app --host 127.0.0.1 --port 8765
pause
