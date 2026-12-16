@echo off
rem ============================================================
rem MT5 Control v2 - Winlator watcher settings
rem Edit the paths below, then save this file (keep it ASCII).
rem Do not add a trailing backslash and do not put quotes
rem inside the value. Avoid ! in paths (cmd delayed expansion).
rem ============================================================

rem Terminal data folder (the folder that contains MQL5\Experts).
rem In MT5: File -> Open Data Folder.
rem Typical Wine / Winlator path:
rem   C:\users\xuser\AppData\Roaming\MetaQuotes\Terminal\0123456789ABCDEF0123456789ABCDEF
rem Replace REPLACE_WITH_TERMINAL_ID with the real folder name.
set "MT5_DATA=C:\users\xuser\AppData\Roaming\MetaQuotes\Terminal\REPLACE_WITH_TERMINAL_ID"

rem Full path to terminal64.exe (usually in the MT5 install folder).
set "TERMINAL=C:\Program Files\MetaTrader 5\terminal64.exe"

rem Full path to metaeditor64.exe (usually next to terminal64.exe).
set "METAEDITOR=C:\Program Files\MetaTrader 5\metaeditor64.exe"

rem 1 = reopen the normal terminal after each backtest, 0 = leave it closed.
set "RESTART_TERMINAL=1"
