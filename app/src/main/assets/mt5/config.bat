@echo off
rem ============================================================
rem MT5 Control v2 - Winlator watcher settings
rem Keep this file ASCII. Do not add a trailing backslash and do
rem not put quotes inside the values. Avoid ! in paths because
rem cmd delayed expansion is enabled in watch.bat.
rem
rem AUTO-DETECTION (recommended):
rem Leave MT5_DATA empty and watch.bat will scan
rem   %APPDATA%\MetaQuotes\Terminal\*
rem   C:\users\*\AppData\Roaming\MetaQuotes\Terminal\*
rem for a folder containing MQL5\Experts (preferring one with
rem origin.txt). MT5_DATA, TERMINAL and METAEDITOR are also
rem rewritten automatically by start_mt5.bat before the watcher
rem starts. The placeholders below are only used when you launch
rem watch.bat manually; watch.bat still auto-detects them if the
rem configured paths do not exist.
rem ============================================================

rem Terminal data folder (the folder that contains MQL5\Experts).
rem Leave empty to auto-detect. You can pin it here if needed.
set "MT5_DATA="

rem Full path to terminal64.exe (leave empty to auto-detect).
set "TERMINAL="

rem Full path to metaeditor64.exe (leave empty to auto-detect).
set "METAEDITOR="

rem 1 = reopen the normal terminal after each backtest, 0 = leave it closed.
set "RESTART_TERMINAL=1"
