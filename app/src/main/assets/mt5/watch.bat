@echo off
setlocal EnableExtensions EnableDelayedExpansion
cd /d "%~dp0"
set "BASE=%~dp0"
set "JOBS_DIR=%BASE%jobs"
set "LOOP_N=0"

if not exist "%BASE%config.bat" (
    echo [mt5ctl] ERROR config.bat not found next to watch.bat
    exit /b 1
)
call "%BASE%config.bat"
if not defined RESTART_TERMINAL set "RESTART_TERMINAL=0"

if not exist "%JOBS_DIR%" md "%JOBS_DIR%" >nul 2>&1

set "HAVE_PS=0"
powershell -NoProfile -Command "exit 0" >nul 2>&1
if not errorlevel 1 set "HAVE_PS=1"

call :resolve_paths
if not defined MT5_DATA echo [mt5ctl] WARN MT5 data folder not detected yet - will auto-detect when MT5 creates it
if not defined TERMINAL echo [mt5ctl] WARN TERMINAL not detected yet
if not defined METAEDITOR echo [mt5ctl] WARN METAEDITOR not detected yet

echo [mt5ctl] watcher starting in !BASE!
echo [mt5ctl] MT5_DATA=!MT5_DATA!
echo [mt5ctl] TERMINAL=!TERMINAL!
echo [mt5ctl] METAEDITOR=!METAEDITOR!
echo [mt5ctl] RESTART_TERMINAL=!RESTART_TERMINAL!
echo [mt5ctl] waiting for jobs in !JOBS_DIR!

:main_loop
rem Live account switch request written by the Android app when the user
rem activates a saved account. Consume it before scanning for jobs.
if exist "%BASE%switch_account.req" (
    move /y "%BASE%switch_account.req" "%BASE%switch_account.last" >nul 2>&1
    if exist "%BASE%switch_account.req" del /f /q "%BASE%switch_account.req" >nul 2>&1
    call :handle_switch_account
)
rem Stop-bot request written by the Android app: restart the terminal clean.
if exist "%BASE%stop_bot.req" (
    move /y "%BASE%stop_bot.req" "%BASE%stop_bot.last" >nul 2>&1
    if exist "%BASE%stop_bot.req" del /f /q "%BASE%stop_bot.req" >nul 2>&1
    call :handle_stop_bot
)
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
set /a LOOP_N+=1
if !LOOP_N! GEQ 4 (
    set "LOOP_N=0"
    call :periodic_sync
)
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
set "FOUND_EX5="
set "EX5_COPIED=0"
set "PREV_EX5="
set "COMPILE_ERRORS="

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
call :write_status error compile "!COMPILE_MSG!" "!COMPILE_EXIT!" "" "!JOB_CLOG!" "!FOUND_EX5!"
exit /b 0
:handle_compile_ok
echo [mt5ctl] compile ok !REQ_EXPERT!: !COMPILE_MSG!
call :write_status done compile "!COMPILE_MSG!" "!COMPILE_EXIT!" "" "!JOB_CLOG!" "!FOUND_EX5!"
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
call :write_status error compile "!COMPILE_MSG!" "!COMPILE_EXIT!" "" "!JOB_CLOG!" "!FOUND_EX5!"
exit /b 0
:bt_compile_ok
echo [mt5ctl] compile ok !REQ_EXPERT!: !COMPILE_MSG!

:bt_after_compile
echo [mt5ctl] preparing backtest !JOB!
taskkill /IM terminal64.exe /F >nul 2>&1
ping -n 2 127.0.0.1 >nul
call :apply_allowlist_snapshot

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
start "" /wait "!TERMINAL!" /config:"%JOBDIR_FULL%tester.ini"
set "TEC=%ERRORLEVEL%"

if exist "%JOBDIR%\report.html" goto :bt_report_ok
echo [mt5ctl] backtest finished without report !JOB!
call :write_status error finishing "backtest finished without report (exit=!TEC!)" "!TEC!" "" "!JOB_CLOG!"
goto :bt_restart

:bt_report_ok
echo [mt5ctl] backtest complete !JOB!
call :write_status done finishing "backtest complete" "!TEC!" "report.html" "!JOB_CLOG!"

:bt_restart
if /i "!RESTART_TERMINAL!"=="1" if defined TERMINAL (
    echo [mt5ctl] restarting terminal
    call :start_terminal_normal
)
exit /b 0

rem ------------------------------------------------------------
rem Live account switch: app rewrote mt5ctl\startup.ini (and saved
rem credentials in prefs), so restart terminal with /config:startup.ini.
:handle_switch_account
echo [mt5ctl] account switch requested - restarting terminal with active account
call :resolve_paths
if not defined TERMINAL (
    echo [mt5ctl] WARN cannot switch account: terminal64.exe not found
    exit /b 0
)
taskkill /IM terminal64.exe /F >nul 2>&1
ping -n 3 127.0.0.1 >nul
call :start_terminal_normal
ping -n 2 127.0.0.1 >nul
exit /b 0

rem ------------------------------------------------------------
rem Stop-bot request: entries are paused in the app; restart the
rem terminal using startup.ini so the next bot/attach starts clean.
:handle_stop_bot
echo [mt5ctl] stop bot requested - restarting terminal
call :resolve_paths
taskkill /IM terminal64.exe /F >nul 2>&1
ping -n 3 127.0.0.1 >nul
call :start_terminal_normal
ping -n 2 127.0.0.1 >nul
exit /b 0

rem Start terminal in the background using startup.ini when present so the
rem selected broker account auto-logs in. Used after switch/backtest.
:start_terminal_normal
if not defined TERMINAL exit /b 0
call :apply_allowlist_snapshot
if exist "%BASE%startup.ini" (
    start "" "!TERMINAL!" /config:"%BASE%startup.ini"
) else (
    start "" "!TERMINAL!"
)
exit /b 0

rem ------------------------------------------------------------
:handle_attach
if not defined REQ_SYMBOL goto :err_missing_symbol
if not defined REQ_PERIOD goto :err_missing_period
echo [mt5ctl] attaching !REQ_EXPERT! on !REQ_SYMBOL! !REQ_PERIOD!
call :write_status running attach "attaching !REQ_EXPERT! to !REQ_SYMBOL! !REQ_PERIOD!" "" "" ""
if exist "%JOBDIR%\inputs.txt" (
    if not defined MT5_DATA call :resolve_paths
    if not defined MT5_DATA (
        echo [mt5ctl] ERROR cannot install preset: MT5 data folder not detected
        call :write_status error attach "cannot install preset: MT5 data folder not detected" "" "" ""
        exit /b 0
    )
    set "PRESET_DIR=!MT5_DATA!\MQL5\Presets"
    if not exist "!PRESET_DIR!" md "!PRESET_DIR!" >nul 2>&1
    copy /y "%JOBDIR%\inputs.txt" "!PRESET_DIR!\!REQ_EXPERT!_!JOB!.set" >nul 2>&1
    if errorlevel 1 (
        echo [mt5ctl] ERROR could not install preset !REQ_EXPERT!_!JOB!.set
        call :write_status error attach "cannot install preset" "" "" ""
        exit /b 0
    )
    echo [mt5ctl] installed preset !REQ_EXPERT!_!JOB!.set
)
taskkill /IM terminal64.exe /F >nul 2>&1
ping -n 2 127.0.0.1 >nul
call :apply_allowlist_snapshot
> "%JOBDIR%\attach.ini" (
    echo([StartUp]
    echo(Expert=!REQ_EXPERT!
    echo(Symbol=!REQ_SYMBOL!
    echo(Period=!REQ_PERIOD!
    if exist "%JOBDIR%\inputs.txt" echo(ExpertParameters=!REQ_EXPERT!_!JOB!.set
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
start "" "!TERMINAL!" /config:"%JOBDIR_FULL%attach.ini"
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
set "FOUND_EX5="
set "EX5_COPIED=0"
set "PREV_EX5="
set "COMPILE_ERRORS="
if not exist "%JOBDIR%\source.mq5" (
    set "COMPILE_MSG=source.mq5 missing"
    exit /b 0
)

rem Make sure paths are resolved and give MT5 a short window to create
rem its AppData data folder on the very first launch.
call :resolve_paths
if defined MT5_DATA goto :ce_have_data
set "WAIT_D=0"
:ce_wait_data
call :detect_data
if defined MT5_DATA goto :ce_have_data
set /a WAIT_D+=1
if !WAIT_D! GEQ 10 goto :ce_have_data
ping -n 2 127.0.0.1 >nul
goto :ce_wait_data
:ce_have_data
if not defined MT5_DATA (
    set "COMPILE_MSG=MT5 data folder (MQL5\Experts) not found - open MT5 once or check config.bat"
    exit /b 0
)
if not defined METAEDITOR (
    set "COMPILE_MSG=metaeditor64.exe not found"
    exit /b 0
)
if not exist "!METAEDITOR!" (
    set "COMPILE_MSG=metaeditor64.exe missing: !METAEDITOR!"
    exit /b 0
)
if not exist "!MT5_DATA!\MQL5\Experts" mkdir "!MT5_DATA!\MQL5\Experts" >nul 2>&1
if not exist "!MT5_DATA!\MQL5\Experts" (
    set "COMPILE_MSG=cannot create !MT5_DATA!\MQL5\Experts"
    exit /b 0
)

set "EXPERT_MQ5=!MT5_DATA!\MQL5\Experts\!REQ_EXPERT!.mq5"
set "EXPERT_EX5=!MT5_DATA!\MQL5\Experts\!REQ_EXPERT!.ex5"

rem Mirror the source into every known Experts folder so MT5 sees it.
call :copy_to_all_experts "%JOBDIR%\source.mq5" "!REQ_EXPERT!.mq5"
if not exist "!EXPERT_MQ5!" copy /y "%JOBDIR%\source.mq5" "!EXPERT_MQ5!" >nul 2>&1
if not exist "!EXPERT_MQ5!" (
    set "COMPILE_MSG=could not write source to !EXPERT_MQ5!"
    exit /b 0
)

del /f /q "%JOBDIR%\compile_raw.log" >nul 2>&1
del /f /q "%JOBDIR%\compile.log" >nul 2>&1

rem Keep a backup of any previous .ex5, then remove all old copies of this
rem expert so a freshly produced file can be identified unambiguously.
set "PREV_EX5="
if exist "!EXPERT_EX5!" (
    copy /y "!EXPERT_EX5!" "%JOBDIR%\previous.ex5" >nul 2>&1
    if exist "%JOBDIR%\previous.ex5" set "PREV_EX5=%JOBDIR%\previous.ex5"
)
call :remove_ex5_all "!REQ_EXPERT!.ex5"

echo [mt5ctl] compiling !REQ_EXPERT! with !METAEDITOR! ...
start "" /wait "!METAEDITOR!" /compile:"!EXPERT_MQ5!" /log:"%JOBDIR_FULL%compile_raw.log"
set "EC=!ERRORLEVEL!"
set "COMPILE_EXIT=!EC!"
call :wait_compile "!EXPERT_EX5!" "%JOBDIR%\compile_raw.log"
ping -n 2 127.0.0.1 >nul

set "JOB_CLOG="
if exist "%JOBDIR%\compile_raw.log" (
    copy /y "%JOBDIR%\compile_raw.log" "%JOBDIR%\compile.log" >nul 2>&1
    if exist "%JOBDIR%\compile.log" set "JOB_CLOG=compile.log"
)
if exist "%JOBDIR%\compile_raw.log" call :count_log_errors "%JOBDIR%\compile_raw.log"

rem Look for the new .ex5 in the expected folder first, then anywhere
rem under MT5_DATA / MT5_DIR / MetaQuotes terminal folders / D:\mt5ctl.
set "FOUND_EX5="
call :find_ex5 "!REQ_EXPERT!.ex5" "!EXPERT_EX5!"
if not defined FOUND_EX5 goto :compile_failed_noex5

rem Copy the freshly compiled .ex5 into every Experts folder.
rem A fresh .ex5 plus compiler-reported errors is not a good build.
if defined COMPILE_ERRORS if not "!COMPILE_ERRORS!"=="0" goto :compile_failed_errors

set "EX5_COPIED=0"
call :copy_to_all_experts "!FOUND_EX5!" "!REQ_EXPERT!.ex5"
set "EX5_COPIED=!COPY_MIRROR_N!"
if not exist "!EXPERT_EX5!" copy /y "!FOUND_EX5!" "!EXPERT_EX5!" >nul 2>&1
if not exist "!EXPERT_EX5!" goto :compile_failed_noex5
for %%F in ("!EXPERT_EX5!") do set "EX5_SIZE=%%~zF"
if not defined EX5_SIZE set "EX5_SIZE=0"
if "!EX5_SIZE!"=="0" goto :compile_failed_noex5
if "!EX5_COPIED!"=="0" set "EX5_COPIED=1"
if not "!FOUND_EX5!"=="!EXPERT_EX5!" (
    echo [mt5ctl] located ex5 at !FOUND_EX5! and copied to !EXPERT_EX5!
)

set "COMPILE_OK=1"
set "COMPILE_MSG=compile ok exit=!EC! ex5=!EXPERT_EX5! copies=!EX5_COPIED!"
if defined COMPILE_ERRORS set "COMPILE_MSG=!COMPILE_MSG! errors=!COMPILE_ERRORS!"
exit /b 0

:compile_failed_noex5
if defined PREV_EX5 (
    echo [mt5ctl] WARN compile produced no new ex5; restoring previous ex5
    call :copy_to_all_experts "!PREV_EX5!" "!REQ_EXPERT!.ex5"
    if defined COMPILE_ERRORS (
        set "COMPILE_MSG=compile failed exit=!EC! errors=!COMPILE_ERRORS! no new ex5 (previous restored)"
    ) else (
        set "COMPILE_MSG=compile failed exit=!EC! no new ex5 found (previous restored)"
    )
    if exist "!EXPERT_EX5!" (
        set "FOUND_EX5=!EXPERT_EX5!"
    ) else (
        set "FOUND_EX5=!PREV_EX5!"
    )
) else (
    if defined COMPILE_ERRORS (
        set "COMPILE_MSG=compile failed exit=!EC! errors=!COMPILE_ERRORS! no ex5 produced"
    ) else (
        set "COMPILE_MSG=compile failed exit=!EC! no ex5 produced"
    )
)
exit /b 0

:compile_failed_errors
set "COMPILE_OK=0"
if defined PREV_EX5 (
    echo [mt5ctl] WARN compile reported errors; restoring previous ex5
    call :copy_to_all_experts "!PREV_EX5!" "!REQ_EXPERT!.ex5"
    if exist "!EXPERT_EX5!" set "FOUND_EX5=!EXPERT_EX5!"
) else (
    call :remove_ex5_all "!REQ_EXPERT!.ex5"
    set "FOUND_EX5="
)
set "COMPILE_MSG=compile failed exit=!EC! errors=!COMPILE_ERRORS! compiler reported errors"
exit /b 0

rem ------------------------------------------------------------
rem Wait for MetaEditor to finish / produce the expected .ex5.
rem %1 = expected ex5 path, %2 = compile log path
:wait_compile
set "WC_N=0"
:wait_compile_loop
if exist "%~1" goto :wait_compile_done
set /a WC_N+=1
if !WC_N! GEQ 30 goto :wait_compile_done
set "WC_RUN=0"
tasklist /FI "IMAGENAME eq metaeditor64.exe" 2>nul | find /I "metaeditor64.exe" >nul && set "WC_RUN=1"
if "!WC_RUN!"=="0" if exist "%~2" goto :wait_compile_done
ping -n 2 127.0.0.1 >nul
goto :wait_compile_loop
:wait_compile_done
exit /b 0

rem ------------------------------------------------------------
rem %1 = raw log path; sets COMPILE_ERRORS when PS is available
:count_log_errors
set "COMPILE_ERRORS="
if not "!HAVE_PS!"=="1" exit /b 0
if not exist "%~1" exit /b 0
set "MT5_RAW_LOG=%~1"
for /f "usebackq delims=" %%c in (`powershell -NoProfile -Command "$p=$env:MT5_RAW_LOG; if(-not (Test-Path -LiteralPath $p)){ exit 0 }; $b=[IO.File]::ReadAllBytes($p); $t=''; if($b.Length -ge 2 -and $b[0] -eq 255 -and $b[1] -eq 254){ $t=[Text.Encoding]::Unicode.GetString($b,2,$b.Length-2) } elseif($b.Length -ge 2 -and $b[0] -eq 254 -and $b[1] -eq 255){ $t=[Text.Encoding]::BigEndianUnicode.GetString($b,2,$b.Length-2) } else { $t=[Text.Encoding]::UTF8.GetString($b); if($t.IndexOf([char]0) -ge 0){ $t=[Text.Encoding]::Unicode.GetString($b) } }; if($t -match 'Result:\s*([0-9]+)\s+error'){ $Matches[1] } elseif($t -match '([0-9]+)\s+error'){ $Matches[1] } else { '0' }" 2^>nul`) do set "COMPILE_ERRORS=%%c"
exit /b 0

rem ------------------------------------------------------------
rem Locate the expected .ex5; fall back to recursive search.
rem %1 = file name, %2 = expected full path
:find_ex5
set "FOUND_EX5="
if exist "%~2" set "FOUND_EX5=%~2"
if defined FOUND_EX5 exit /b 0
if exist "%JOBDIR%\%~1" set "FOUND_EX5=%JOBDIR%\%~1"
if defined FOUND_EX5 exit /b 0
if exist "%BASE%%~1" set "FOUND_EX5=%BASE%%~1"
if defined FOUND_EX5 exit /b 0
if defined MT5_DIR if exist "!MT5_DIR!\%~1" set "FOUND_EX5=!MT5_DIR!\%~1"
if defined FOUND_EX5 exit /b 0
if defined MT5_DIR if exist "!MT5_DIR!\MQL5\Experts\%~1" set "FOUND_EX5=!MT5_DIR!\MQL5\Experts\%~1"
if defined FOUND_EX5 exit /b 0
if defined MT5_DATA (
    for /f "delims=" %%F in ('dir /b /s /a-d "!MT5_DATA!\%~1" 2^>nul') do if not defined FOUND_EX5 set "FOUND_EX5=%%~fF"
)
if defined FOUND_EX5 exit /b 0
if defined MT5_DIR (
    for /f "delims=" %%F in ('dir /b /s /a-d "!MT5_DIR!\%~1" 2^>nul') do if not defined FOUND_EX5 set "FOUND_EX5=%%~fF"
)
if defined FOUND_EX5 exit /b 0
if defined APPDATA (
    for /f "delims=" %%F in ('dir /b /s /a-d "!APPDATA!\MetaQuotes\Terminal\%~1" 2^>nul') do if not defined FOUND_EX5 set "FOUND_EX5=%%~fF"
)
if defined FOUND_EX5 exit /b 0
for /d %%U in ("C:\users\*") do (
    if not defined FOUND_EX5 if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
        for /f "delims=" %%F in ('dir /b /s /a-d "%%~fU\AppData\Roaming\MetaQuotes\Terminal\%~1" 2^>nul') do if not defined FOUND_EX5 set "FOUND_EX5=%%~fF"
    )
)
exit /b 0

rem ------------------------------------------------------------
rem Apply a path-detection repair when config values are missing/stale.
:resolve_paths
if defined MT5_DATA (
    call :validate_data_dir "!MT5_DATA!"
    if errorlevel 1 set "MT5_DATA="
)
if not defined MT5_DATA call :detect_data
if defined TERMINAL if not exist "!TERMINAL!" (
    set "TERMINAL="
    set "MT5_DIR="
)
if not defined TERMINAL call :find_terminal
if defined TERMINAL (
    for %%F in ("!TERMINAL!") do set "MT5_DIR=%%~dpF"
    if "!MT5_DIR:~-1!"=="\" set "MT5_DIR=!MT5_DIR:~0,-1!"
)
if defined METAEDITOR if not exist "!METAEDITOR!" set "METAEDITOR="
if not defined METAEDITOR call :find_metaeditor
goto :eof

:validate_data_dir
if not exist "%~1\MQL5" exit /b 1
if not exist "%~1\MQL5\Experts" mkdir "%~1\MQL5\Experts" >nul 2>&1
if not exist "%~1\MQL5\Experts" exit /b 1
exit /b 0

:detect_data
set "MT5_DATA="
set "MT5_HAS_ORIGIN=0"
if defined APPDATA (
    for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do call :consider_data "%%~fT"
)
for /d %%U in ("C:\users\*") do (
    if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
        for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do call :consider_data "%%~fT"
    )
)
if not defined MT5_DATA if defined MT5_DIR (
    if exist "!MT5_DIR!\MQL5\Experts" set "MT5_DATA=!MT5_DIR!"
)
goto :eof

:consider_data
if not exist "%~1\MQL5" goto :eof
if not exist "%~1\MQL5\Experts" mkdir "%~1\MQL5\Experts" >nul 2>&1
if not exist "%~1\MQL5\Experts" goto :eof
if not exist "%~1\origin.txt" (
    if not defined MT5_DATA set "MT5_DATA=%~1"
    goto :eof
)
if "!MT5_HAS_ORIGIN!"=="1" goto :eof
set "MT5_DATA=%~1"
set "MT5_HAS_ORIGIN=1"
goto :eof

rem ------------------------------------------------------------
:find_terminal
set "TERMINAL="
if exist "C:\MT5\terminal64.exe" set "TERMINAL=C:\MT5\terminal64.exe"
if not defined TERMINAL if exist "%ProgramFiles%\MetaTrader 5\terminal64.exe" set "TERMINAL=%ProgramFiles%\MetaTrader 5\terminal64.exe"
if not defined TERMINAL if exist "C:\Program Files\MetaTrader 5\terminal64.exe" set "TERMINAL=C:\Program Files\MetaTrader 5\terminal64.exe"
if not defined TERMINAL if exist "C:\Program Files (x86)\MetaTrader 5\terminal64.exe" set "TERMINAL=C:\Program Files (x86)\MetaTrader 5\terminal64.exe"
if defined TERMINAL goto :eof
for /d %%P in ("%ProgramFiles%\*") do if not defined TERMINAL if exist "%%~fP\terminal64.exe" set "TERMINAL=%%~fP\terminal64.exe"
for /d %%P in ("C:\Program Files\*") do if not defined TERMINAL if exist "%%~fP\terminal64.exe" set "TERMINAL=%%~fP\terminal64.exe"
for /d %%P in ("C:\Program Files (x86)\*") do if not defined TERMINAL if exist "%%~fP\terminal64.exe" set "TERMINAL=%%~fP\terminal64.exe"
goto :eof

:find_metaeditor
set "METAEDITOR="
if defined TERMINAL (
    for %%F in ("!TERMINAL!") do set "T_DIR=%%~dpF"
    if "!T_DIR:~-1!"=="\" set "T_DIR=!T_DIR:~0,-1!"
    if exist "!T_DIR!\metaeditor64.exe" set "METAEDITOR=!T_DIR!\metaeditor64.exe"
)
if defined METAEDITOR goto :eof
if exist "C:\MT5\metaeditor64.exe" set "METAEDITOR=C:\MT5\metaeditor64.exe"
if not defined METAEDITOR if exist "%ProgramFiles%\MetaTrader 5\metaeditor64.exe" set "METAEDITOR=%ProgramFiles%\MetaTrader 5\metaeditor64.exe"
if not defined METAEDITOR if exist "C:\Program Files\MetaTrader 5\metaeditor64.exe" set "METAEDITOR=C:\Program Files\MetaTrader 5\metaeditor64.exe"
if not defined METAEDITOR if exist "C:\Program Files (x86)\MetaTrader 5\metaeditor64.exe" set "METAEDITOR=C:\Program Files (x86)\MetaTrader 5\metaeditor64.exe"
if defined METAEDITOR goto :eof
for /d %%P in ("%ProgramFiles%\*") do if not defined METAEDITOR if exist "%%~fP\metaeditor64.exe" set "METAEDITOR=%%~fP\metaeditor64.exe"
for /d %%P in ("C:\Program Files\*") do if not defined METAEDITOR if exist "%%~fP\metaeditor64.exe" set "METAEDITOR=%%~fP\metaeditor64.exe"
for /d %%P in ("C:\Program Files (x86)\*") do if not defined METAEDITOR if exist "%%~fP\metaeditor64.exe" set "METAEDITOR=%%~fP\metaeditor64.exe"
goto :eof

rem ------------------------------------------------------------
:periodic_sync
if not defined MT5_DATA call :resolve_paths
if defined MT5_DATA (
    if not exist "!MT5_DATA!\MQL5\Experts" call :resolve_paths
)
if exist "%BASE%MT5Control.mq5" call :copy_to_all_experts "%BASE%MT5Control.mq5" "MT5Control.mq5"
if exist "%BASE%MT5Control.ex5" call :copy_to_all_experts "%BASE%MT5Control.ex5" "MT5Control.ex5"
exit /b 0

rem %1 = source file, %2 = destination file name
:copy_to_all_experts
set "CTA_SRC=%~1"
set "CTA_NAME=%~2"
if not exist "%CTA_SRC%" exit /b 0
set "COPY_MIRROR_N=0"
if defined MT5_DATA call :copy_experts_one "!MT5_DATA!" "!CTA_SRC!" "!CTA_NAME!"
if defined MT5_DIR call :copy_experts_one "!MT5_DIR!" "!CTA_SRC!" "!CTA_NAME!"
if defined APPDATA (
    for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do call :copy_experts_one "%%~fT" "!CTA_SRC!" "!CTA_NAME!"
)
for /d %%U in ("C:\users\*") do (
    if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
        for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do call :copy_experts_one "%%~fT" "!CTA_SRC!" "!CTA_NAME!"
    )
)
exit /b 0

:copy_experts_one
rem %1 = data/install root, %2 = source, %3 = destination name
if "%~1"=="" exit /b 0
if not exist "%~1\MQL5" exit /b 0
if not exist "%~1\MQL5\Experts" mkdir "%~1\MQL5\Experts" >nul 2>&1
if not exist "%~1\MQL5\Experts" exit /b 0
if /i "%~1\MQL5\Experts\%~3"=="%~2" exit /b 0
copy /y "%~2" "%~1\MQL5\Experts\%~3" >nul 2>&1
if not errorlevel 1 set /a COPY_MIRROR_N+=1
exit /b 0

rem %1 = ex5 file name (e.g. MyEA.ex5) to delete from all known Experts dirs
:remove_ex5_all
set "RX_NAME=%~1"
del /f /q "%BASE%%RX_NAME%" >nul 2>&1
if defined MT5_DATA del /f /q "!MT5_DATA!\MQL5\Experts\!RX_NAME!" >nul 2>&1
if defined MT5_DIR del /f /q "!MT5_DIR!\MQL5\Experts\!RX_NAME!" >nul 2>&1
if defined MT5_DIR del /f /q "!MT5_DIR!\!RX_NAME!" >nul 2>&1
if defined APPDATA (
    for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do del /f /q "%%~fT\MQL5\Experts\!RX_NAME!" >nul 2>&1
)
for /d %%U in ("C:\users\*") do (
    if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
        for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do del /f /q "%%~fT\MQL5\Experts\!RX_NAME!" >nul 2>&1
    )
)
exit /b 0

rem ------------------------------------------------------------
:write_status
rem %1=state %2=stage %3=message %4=exit_code %5=report %6=compile_log %7=ex5_path
set "ST_STATE=%~1"
set "ST_STAGE=%~2"
set "ST_MSG=%~3"
set "ST_EXIT=%~4"
set "ST_REPORT=%~5"
set "ST_CLOG=%~6"
set "ST_EX5=%~7"
call :get_now
> "%JOBDIR%\status.tmp" (
    echo(state=!ST_STATE!
    echo(stage=!ST_STAGE!
    if defined ST_EXIT echo(exit_code=!ST_EXIT!
    echo(message=!ST_MSG!
    echo(updated_at=!NOW!
    if defined ST_REPORT echo(report=!ST_REPORT!
    if defined ST_CLOG echo(compile_log=!ST_CLOG!
    if defined ST_EX5 echo(ex5_path=!ST_EX5!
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

rem ------------------------------------------------------------
rem Restart-proof WebRequest allowlist. The Android app keeps an
rem authoritative snapshot at D:\mt5ctl\allowlist\common.ini
rem (BASE + allowlist\common.ini). MT5 only reads config\common.ini
rem at startup and rewrites it on exit, so re-apply the snapshot after
rem every kill and before every terminal start.
:apply_allowlist_snapshot
if not exist "%BASE%allowlist\common.ini" exit /b 0
call :resolve_paths
if defined MT5_DATA call :copy_allowlist_to "!MT5_DATA!"
if defined MT5_DIR if exist "!MT5_DIR!\MQL5" call :copy_allowlist_to "!MT5_DIR!"
if defined APPDATA (
    for /d %%T in ("!APPDATA!\MetaQuotes\Terminal\*") do call :copy_allowlist_to "%%~fT"
)
for /d %%U in ("C:\users\*") do (
    if exist "%%~fU\AppData\Roaming\MetaQuotes\Terminal" (
        for /d %%T in ("%%~fU\AppData\Roaming\MetaQuotes\Terminal\*") do call :copy_allowlist_to "%%~fT"
    )
)
exit /b 0

:copy_allowlist_to
rem %1 = terminal data dir (config\common.ini lives there)
if "%~1"=="" exit /b 0
if not exist "%~1\config" md "%~1\config" >nul 2>&1
if not exist "%~1\config" exit /b 0
copy /y "%BASE%allowlist\common.ini" "%~1\config\common.ini" >nul 2>&1
if not errorlevel 1 echo [mt5ctl] allowlist snapshot applied to %~1
exit /b 0
