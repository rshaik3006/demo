@echo off
rem Starts Job Agent on Windows. The first run downloads what it needs, so it takes a few minutes.
cd /d "%~dp0"
set "JV="
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version"') do if not defined JV set "JV=%%~v"
for /f "delims=.-" %%m in ("%JV%") do set "JV=%%m"
if not defined JV set "JV=0"
if %JV% LSS 21 (
  echo Java 21 or newer is needed. Install it from https://adoptium.net and run this again.
  pause
  exit /b 1
)
if defined ANTHROPIC_API_KEY goto run
if exist .env goto run
set /p "KEY=Paste your Claude API key (from https://platform.claude.com), then press Enter: "
if not defined KEY (
  echo No key entered.
  pause
  exit /b 1
)
>.env echo ANTHROPIC_API_KEY=%KEY%
echo Saved in .env on this computer. Git ignores that file.
:run
echo Starting. When you see "Started JobAgentApplication", open http://localhost:8080
call mvnw.cmd -q spring-boot:run
pause
