@echo off
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"
set "BASE=%~dp0"
set "JOBS_DIR=%BASE%jobs"

if not exist "%BASE%config.bat" (
    echo [mt5ctl] ERROR config.bat not found next to watch.bat
    exit /b 1
)
call "%BASE%config.bat"

if not defined MT5_DATA (
    echo [mt5ctl] ERROR MT5_DATA is not set in config.bat
    exit /b 1
)
if not exist "!MT5_DATA!\MQL5\Experts" (
    echo [mt5ctl] ERROR MT5_DATA MQL5\Experts folder not found: !MT5_DATA!
    exit /b 1
)
if not defined TERMINAL (
    echo [mt5ctl] ERROR TERMINAL is not set in config.bat
    exit /b 1
)
if not exist "!TERMINAL!" (
    echo [mt5ctl] ERROR TERMINAL not found: !TERMINAL!
    exit /b 1
)
if not defined METAEDITOR (
    echo [mt5ctl] ERROR METAEDITOR is not set in config.bat
    exit /b 1
)
if not exist "!METAEDITOR!" (
    echo [mt5ctl] ERROR METAEDITOR not found: !METAEDITOR!
    exit /b 1
)
if not defined RESTART_TERMINAL set "RESTART_TERMINAL=0"

if not exist "%JOBS_DIR%" md "%JOBS_DIR%" >nul 2>&1

set "HAVE_PS=0"
powershell -NoProfile -Command "exit 0" >nul 2>&1
if not errorlevel 1 set "HAVE_PS=1"

echo [mt5ctl] watcher starting in !BASE!
echo [mt5ctl] MT5_DATA=!MT5_DATA!
echo [mt5ctl] TERMINAL=!TERMINAL!
echo [mt5ctl] METAEDITOR=!METAEDITOR!
echo [mt5ctl] RESTART_TERMINAL=!RESTART_TERMINAL!
echo [mt5ctl] waiting for jobs in !JOBS_DIR!

:main_loop
set "JOB="
for /f "delims=" %%D in ('dir /b /ad /on "%JOBS_DIR%\job_*" 2^>nul') do (
    if not defined JOB (
        if exist "%JOBS_DIR%\%%D\request.txt" (
            if not exist "%JOBS_DIR%\%%D\status.txt" (
                set "JOB=%%D"
            )
        )
    )
)
if defined JOB goto :job_found
goto :sleep

:job_found
set "JOBDIR=%JOBS_DIR%\!JOB!"
set "JOBDIR_FULL=!JOBDIR!\"
move /y "!JOBDIR!\request.txt" "!JOBDIR!\request.done" >nul 2>&1
if errorlevel 1 (
    echo [mt5ctl] WARN could not move request.txt for !JOB!
    goto :sleep
)
echo [mt5ctl] picked up !JOB!
call :handle_job
goto :sleep

:sleep
ping -n 3 127.0.0.1 >nul
goto :main_loop

rem ------------------------------------------------------------
:handle_job
set "REQ_TYPE="
set "REQ_EXPERT="
set "REQ_SOURCE="
set "REQ_CREATED_AT="
set "REQ_SYMBOL="
set "REQ_PERIOD="
set "REQ_MODEL="
set "REQ_FROM="
set "REQ_TO="
set "REQ_DEPOSIT="
set "REQ_CURRENCY="
set "REQ_LEVERAGE="
set "REQ_OPTIMIZATION="
set "REQ_FORWARD="
set "REQ_EXECUTION="
set "REQ_VISUAL="
set "JOB_CLOG="
set "COMPILE_OK=0"
set "COMPILE_MSG="
set "COMPILE_EXIT="

call :parse_request "!JOBDIR!\request.done"

if not defined REQ_TYPE goto :err_bad_type
if /i "!REQ_TYPE!"=="compile" goto :req_type_ok
if /i "!REQ_TYPE!"=="backtest" goto :req_type_ok
if /i "!REQ_TYPE!"=="attach" goto :req_type_ok
goto :err_bad_type

:err_bad_type
echo [mt5ctl] ERROR invalid or missing type in !JOB!
call :write_status error finishing "invalid request type" "" "" ""
exit /b 0

:req_type_ok
if not defined REQ_EXPERT goto :err_bad_expert
set "EXPERT_OK=0"
echo(!REQ_EXPERT!| findstr /r /c:"^[A-Za-z0-9_-][A-Za-z0-9_-]*$" >nul
if not errorlevel 1 set "EXPERT_OK=1"
if not "!EXPERT_OK!"=="1" goto :err_bad_expert

if /i "!REQ_TYPE!"=="compile" goto :handle_compile
if /i "!REQ_TYPE!"=="attach" goto :handle_attach

if not defined REQ_MODEL set "REQ_MODEL=0"
if not defined REQ_OPTIMIZATION set "REQ_OPTIMIZATION=0"
if not defined REQ_FORWARD set "REQ_FORWARD=0"
if not defined REQ_EXECUTION set "REQ_EXECUTION=0"
if not defined REQ_VISUAL set "REQ_VISUAL=0"

if not defined REQ_SYMBOL goto :err_missing_symbol
if not defined REQ_PERIOD goto :err_missing_period
if not defined REQ_FROM goto :err_missing_from
if not defined REQ_TO goto :err_missing_to
if not defined REQ_DEPOSIT goto :err_missing_deposit
if not defined REQ_CURRENCY goto :err_missing_currency
if not defined REQ_LEVERAGE goto :err_missing_leverage
goto :handle_backtest

:err_bad_expert
echo [mt5ctl] ERROR invalid or missing expert name in !JOB!
call :write_status error finishing "invalid expert name" "" "" ""
exit /b 0

:err_missing_symbol
echo [mt5ctl] ERROR missing symbol in !JOB!
call :write_status error tester "missing symbol" "" "" ""
exit /b 0
:err_missing_period
echo [mt5ctl] ERROR missing period in !JOB!
call :write_status error tester "missing period" "" "" ""
exit /b 0
:err_missing_from
echo [mt5ctl] ERROR missing from date in !JOB!
call :write_status error tester "missing from date" "" "" ""
exit /b 0
:err_missing_to
echo [mt5ctl] ERROR missing to date in !JOB!
call :write_status error tester "missing to date" "" "" ""
exit /b 0
:err_missing_deposit
echo [mt5ctl] ERROR missing deposit in !JOB!
call :write_status error tester "missing deposit" "" "" ""
exit /b 0
:err_missing_currency
echo [mt5ctl] ERROR missing currency in !JOB!
call :write_status error tester "missing currency" "" "" ""
exit /b 0
:err_missing_leverage
echo [mt5ctl] ERROR missing leverage in !JOB!
call :write_status error tester "missing leverage" "" "" ""
exit /b 0

rem ------------------------------------------------------------
:handle_compile
call :write_status running compile "compile running" "" "" ""
call :compile_expert
if "!COMPILE_OK!"=="1" goto :handle_compile_ok
echo [mt5ctl] compile failed !REQ_EXPERT!: !COMPILE_MSG!
call :write_status error compile "!COMPILE_MSG!" "!COMPILE_EXIT!" "" "!JOB_CLOG!"
exit /b 0
:handle_compile_ok
echo [mt5ctl] compile ok !REQ_EXPERT!: !COMPILE_MSG!
call :write_status done compile "!COMPILE_MSG!" "!COMPILE_EXIT!" "" "!JOB_CLOG!"
exit /b 0

rem ------------------------------------------------------------
:handle_backtest
if /i "!REQ_SOURCE!"=="source.mq5" goto :bt_compile
goto :bt_after_compile

:bt_compile
call :write_status running compile "compile running" "" "" ""
call :compile_expert
if "!COMPILE_OK!"=="1" goto :bt_compile_ok
echo [mt5ctl] compile failed !REQ_EXPERT!: !COMPILE_MSG!
call :write_status error compile "!COMPILE_MSG!" "!COMPILE_EXIT!" "" "!JOB_CLOG!"
exit /b 0
:bt_compile_ok
echo [mt5ctl] compile ok !REQ_EXPERT!: !COMPILE_MSG!

:bt_after_compile
echo [mt5ctl] preparing backtest !JOB!
taskkill /IM terminal64.exe /F >nul 2>&1
ping -n 2 127.0.0.1 >nul

set "REPORT_FULL=%JOBDIR_FULL%report.html"
set "REQ_SHUTDOWN=1"
if "!REQ_VISUAL!"=="1" set "REQ_SHUTDOWN=0"
del /f /q "%JOBDIR%\report.html" >nul 2>&1
> "%JOBDIR%\tester.ini" (
    echo([Tester]
    echo(Expert=!REQ_EXPERT!
    echo(Symbol=!REQ_SYMBOL!
    echo(Period=!REQ_PERIOD!
    echo(Model=!REQ_MODEL!
    echo(FromDate=!REQ_FROM!
    echo(ToDate=!REQ_TO!
    echo(Deposit=!REQ_DEPOSIT!
    echo(Currency=!REQ_CURRENCY!
    echo(Leverage=!REQ_LEVERAGE!
    echo(Optimization=!REQ_OPTIMIZATION!
    echo(ForwardMode=!REQ_FORWARD!
    echo(ExecutionMode=!REQ_EXECUTION!
    echo(Visual=!REQ_VISUAL!
    echo(ReplaceReport=1
    echo(ShutdownTerminal=!REQ_SHUTDOWN!
    echo(Report=!REPORT_FULL!
)
if not exist "%JOBDIR%\tester.ini" goto :err_ini

if not exist "%JOBDIR%\inputs.txt" goto :bt_ini_done
>> "%JOBDIR%\tester.ini" echo([TesterInputs]
for /f "usebackq tokens=1,* delims==" %%A in ("%JOBDIR%\inputs.txt") do (
    set "IN_NAME=%%A"
    set "IN_VAL=%%B"
    call :trim_var IN_NAME
    call :trim_var IN_VAL
    if defined IN_NAME (
        if defined IN_VAL (
            >> "%JOBDIR%\tester.ini" echo(!IN_NAME!=!IN_VAL!^|^|!IN_VAL!^|^|0^|^|!IN_VAL!^|^|N
        )
    )
)
goto :bt_ini_done

:err_ini
echo [mt5ctl] ERROR could not write tester.ini for !JOB!
call :write_status error tester "cannot write tester.ini" "" "" "!JOB_CLOG!"
exit /b 0

:bt_ini_done
echo [mt5ctl] starting backtest !JOB! !REQ_EXPERT! !REQ_SYMBOL! !REQ_PERIOD!
call :write_status running tester "backtest running" "" "" "!JOB_CLOG!"
start "" /wait "%TERMINAL%" /config:"%JOBDIR_FULL%tester.ini"
set "TEC=%ERRORLEVEL%"

if exist "%JOBDIR%\report.html" goto :bt_report_ok
echo [mt5ctl] backtest finished without report !JOB!
call :write_status error finishing "backtest finished without report (exit=!TEC!)" "!TEC!" "" "!JOB_CLOG!"
goto :bt_restart

:bt_report_ok
echo [mt5ctl] backtest complete !JOB!
call :write_status done finishing "backtest complete" "!TEC!" "report.html" "!JOB_CLOG!"

:bt_restart
if /i "!RESTART_TERMINAL!"=="1" (
    echo [mt5ctl] restarting terminal
    start "" "%TERMINAL%"
)
exit /b 0

rem ------------------------------------------------------------
:handle_attach
if not defined REQ_SYMBOL goto :err_missing_symbol
if not defined REQ_PERIOD goto :err_missing_period
echo [mt5ctl] attaching !REQ_EXPERT! on !REQ_SYMBOL! !REQ_PERIOD!
call :write_status running attach "attaching !REQ_EXPERT! to !REQ_SYMBOL! !REQ_PERIOD!" "" "" ""
taskkill /IM terminal64.exe /F >nul 2>&1
ping -n 2 127.0.0.1 >nul
> "%JOBDIR%\attach.ini" (
    echo([StartUp]
    echo(Expert=!REQ_EXPERT!
    echo(Symbol=!REQ_SYMBOL!
    echo(Period=!REQ_PERIOD!
    echo([Experts]
    echo(Enabled=1
    echo(AllowDllImport=1
    echo(WebRequest=1
)
if not exist "%JOBDIR%\attach.ini" (
    echo [mt5ctl] ERROR could not write attach.ini for !JOB!
    call :write_status error attach "cannot write attach.ini" "" "" ""
    exit /b 0
)
start "" "%TERMINAL%" /config:"%JOBDIR_FULL%attach.ini"
call :write_status done finishing "attached !REQ_EXPERT! on !REQ_SYMBOL! !REQ_PERIOD!" "0" "" ""
exit /b 0

rem ------------------------------------------------------------
:parse_request
rem %1 = request file path
for /f "usebackq tokens=1,* delims==" %%A in ("%~1") do (
    set "RK=%%A"
    set "RV=%%B"
    call :trim_var RK
    call :trim_var RV
    if /i "!RK!"=="type" set "REQ_TYPE=!RV!"
    if /i "!RK!"=="expert" set "REQ_EXPERT=!RV!"
    if /i "!RK!"=="source" set "REQ_SOURCE=!RV!"
    if /i "!RK!"=="created_at" set "REQ_CREATED_AT=!RV!"
    if /i "!RK!"=="symbol" set "REQ_SYMBOL=!RV!"
    if /i "!RK!"=="period" set "REQ_PERIOD=!RV!"
    if /i "!RK!"=="model" set "REQ_MODEL=!RV!"
    if /i "!RK!"=="from" set "REQ_FROM=!RV!"
    if /i "!RK!"=="to" set "REQ_TO=!RV!"
    if /i "!RK!"=="deposit" set "REQ_DEPOSIT=!RV!"
    if /i "!RK!"=="currency" set "REQ_CURRENCY=!RV!"
    if /i "!RK!"=="leverage" set "REQ_LEVERAGE=!RV!"
    if /i "!RK!"=="optimization" set "REQ_OPTIMIZATION=!RV!"
    if /i "!RK!"=="forward" set "REQ_FORWARD=!RV!"
    if /i "!RK!"=="execution" set "REQ_EXECUTION=!RV!"
    if /i "!RK!"=="visual" set "REQ_VISUAL=!RV!"
)
exit /b 0

rem ------------------------------------------------------------
:trim_var
rem trims leading whitespace (for/f tokens=*) then trailing spaces
for /f "tokens=*" %%T in ("!%~1!") do set "%~1=%%T"
:trim_var_trail
set "_TV=!%~1!"
if not defined _TV exit /b 0
if "!_TV:~-1!"==" " (
    set "%~1=!_TV:~0,-1!"
    goto :trim_var_trail
)
exit /b 0

rem ------------------------------------------------------------
:compile_expert
set "COMPILE_OK=0"
set "COMPILE_MSG="
set "COMPILE_EXIT="
if not exist "%JOBDIR%\source.mq5" (
    set "COMPILE_MSG=source.mq5 missing"
    exit /b 0
)
set "EXPERT_MQ5=%MT5_DATA%\MQL5\Experts\!REQ_EXPERT!.mq5"
set "EXPERT_EX5=%MT5_DATA%\MQL5\Experts\!REQ_EXPERT!.ex5"
copy /y "%JOBDIR%\source.mq5" "%EXPERT_MQ5%" >nul
if errorlevel 1 (
    set "COMPILE_MSG=copy source failed"
    exit /b 0
)
del /f /q "%EXPERT_EX5%" >nul 2>&1
del /f /q "%JOBDIR%\compile_raw.log" >nul 2>&1
del /f /q "%JOBDIR%\compile.log" >nul 2>&1

echo [mt5ctl] compiling !REQ_EXPERT! ...
start "" /wait "%METAEDITOR%" /compile:"%EXPERT_MQ5%" /log:"%JOBDIR_FULL%compile_raw.log"
set "EC=%ERRORLEVEL%"
set "COMPILE_EXIT=!EC!"

set "JOB_CLOG="
if exist "%JOBDIR%\compile_raw.log" (
    copy /y "%JOBDIR%\compile_raw.log" "%JOBDIR%\compile.log" >nul 2>&1
    if exist "%JOBDIR%\compile.log" set "JOB_CLOG=compile.log"
)

set "ERRCOUNT="
if not "!HAVE_PS!"=="1" goto :compile_after_errcount
if not exist "%JOBDIR%\compile_raw.log" goto :compile_after_errcount
set "MT5_RAW_LOG=%JOBDIR%\compile_raw.log"
for /f "usebackq delims=" %%c in (`powershell -NoProfile -Command "$t=[IO.File]::ReadAllText($env:MT5_RAW_LOG); if($t -match '([0-9]+) error'){ $Matches[1] }" 2^>nul`) do set "ERRCOUNT=%%c"
:compile_after_errcount

if not "!EC!"=="0" goto :compile_failed
if defined ERRCOUNT if not "!ERRCOUNT!"=="0" goto :compile_failed
if not exist "%EXPERT_EX5%" goto :compile_failed_noex5
set "COMPILE_OK=1"
set "COMPILE_MSG=compile ok exit=!EC!"
if defined ERRCOUNT set "COMPILE_MSG=compile ok errors=!ERRCOUNT!"
exit /b 0

:compile_failed_noex5
set "COMPILE_MSG=compile failed exit=!EC! no ex5"
exit /b 0

:compile_failed
if defined ERRCOUNT (
    set "COMPILE_MSG=compile failed exit=!EC! errors=!ERRCOUNT!"
) else (
    set "COMPILE_MSG=compile failed exit=!EC!"
)
exit /b 0

rem ------------------------------------------------------------
:write_status
rem %1=state %2=stage %3=message %4=exit_code %5=report %6=compile_log
set "ST_STATE=%~1"
set "ST_STAGE=%~2"
set "ST_MSG=%~3"
set "ST_EXIT=%~4"
set "ST_REPORT=%~5"
set "ST_CLOG=%~6"
call :get_now
> "%JOBDIR%\status.tmp" (
    echo(state=!ST_STATE!
    echo(stage=!ST_STAGE!
    if defined ST_EXIT echo(exit_code=!ST_EXIT!
    echo(message=!ST_MSG!
    echo(updated_at=!NOW!
    if defined ST_REPORT echo(report=!ST_REPORT!
    if defined ST_CLOG echo(compile_log=!ST_CLOG!
)
move /y "%JOBDIR%\status.tmp" "%JOBDIR%\status.txt" >nul 2>&1
exit /b 0

rem ------------------------------------------------------------
:get_now
set "NOW="
if not "!HAVE_PS!"=="1" goto :get_now_fallback
for /f "usebackq delims=" %%t in (`powershell -NoProfile -Command "[DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()" 2^>nul`) do set "NOW=%%t"
if defined NOW exit /b 0
:get_now_fallback
set "NOW=%TIME%"
set "NOW=!NOW::=!"
set "NOW=!NOW:.=!"
set "NOW=!NOW:,=!"
set "NOW=!NOW: =_!"
exit /b 0
