# MT5 Control v2 — Winlator job watcher

Windows-side script that watches `jobs\job_*` in the Winlator shared folder
for requests from the MT5 Control Android app, compiles `.mq5` sources with
MetaEditor and runs MT5 Strategy Tester backtests.

> **Demo / testing only.** Use a **demo** MT5 account. Backtests are not a
> promise of live performance, and running Wine + MT5 on a phone can throttle
> or stop under heat/low memory. Never use this with a live account.

## Files

| File | Purpose |
|---|---|
| `watch.bat` | Polling watcher (run once per Winlator container session). |
| `config.bat` | Your paths and settings. Edit this before starting. |
| `README.md` | This guide. |

## 1. Copy into the shared folder

Copy the contents of this `winlator/` folder into the shared folder mapped
into Winlator, e.g.:

```
/sdcard/MT5Lab/mt5ctl/   ->   D:\mt5ctl\
  watch.bat
  config.bat
  jobs\
```

The `jobs\` folder is created automatically if missing. The Android app must
use the same shared tree (`<shared>/mt5ctl/jobs/`).

## 2. Find your MT5 paths and edit `config.bat`

In MT5: **File → Open Data Folder**. That opens the terminal data folder
(the one containing `MQL5\Experts`). Copy that path into `config.bat` as
`MT5_DATA`.

- `MT5_DATA`: usually
  `C:\users\xuser\AppData\Roaming\MetaQuotes\Terminal\<32-hex-id>`
  (exact id varies; in portable mode it may be `<install>\MQL5`'s parent).
- `TERMINAL`: full path to `terminal64.exe`, typically
  `C:\Program Files\MetaTrader 5\terminal64.exe` (or the broker's install
  folder).
- `METAEDITOR`: full path to `metaeditor64.exe`, usually next to
  `terminal64.exe`.
- `RESTART_TERMINAL=1` reopens the normal terminal after each backtest;
  `0` leaves it closed.

Use backslashes, no trailing backslash, no extra quotes inside the value.
Avoid `!` in paths (cmd delayed expansion); spaces are fine.

`watch.bat` stops with a clear `[mt5ctl] ERROR ...` if the config or any
configured path is missing.

## 3. Start the watcher

Start it once per container session and leave the window open:

- Double-click `watch.bat` in Wine Explorer, or
- create a Winlator shortcut running `cmd /c D:\mt5ctl\watch.bat`, or
- from a Wine command prompt: `wine cmd /c D:\mt5ctl\watch.bat`.

It prints `[mt5ctl] waiting for jobs in ...` and polls every ~2 s using
`ping -n 3 127.0.0.1` (Wine's `timeout` is unreliable).

## 4. Manual smoke test

Let the Android app create jobs, or create one by hand in `D:\mt5ctl\jobs\`:

**Compile job**

1. Create `D:\mt5ctl\jobs\job_1\`.
2. Put a valid expert as `source.mq5`.
3. Create `request.txt` (write it **last**):
   ```
   type=compile
   expert=MyExpert
   source=source.mq5
   created_at=1734440000123
   ```
4. The watcher moves `request.txt` to `request.done`, writes `compile_raw.log`
   and `compile.log`, and updates `status.txt`.

**Backtest job** (existing compiled expert, or add `source=source.mq5` to
recompile first):

```
type=backtest
expert=MyExpert
source=source.mq5
created_at=1734440000123
symbol=EURUSD
period=M15
model=1
from=2025.01.01
to=2025.06.30
deposit=10000
currency=USD
leverage=1:100
optimization=0
forward=0
execution=0
```

Optional `inputs.txt` next to `request.txt`, one `Name=Value` per line:

```
InpSymbol=EURUSD
InpLot=0.01
```

The watcher generates `tester.ini` (`[Tester]` + `[TesterInputs]`), closes any
running `terminal64.exe`, runs the terminal with `/config:...tester.ini`, and
writes `report.html` into the job folder if the backtest produced one.

Expected `status.txt` (key=value, one per line):

```
state=done
stage=finishing
exit_code=0
message=backtest complete
updated_at=1734440060123
report=report.html
compile_log=compile.log
```

Fields: `state=running|done|error`, `stage=compile|tester|finishing`,
`message` (single-line ASCII), optional `exit_code`, `report`
(`report.html`), `compile_log` (`compile.log`), and `updated_at` (epoch ms if
PowerShell is available, otherwise a numeric-ish fallback). Status is written
to `status.tmp` then moved over `status.txt`.

## Behaviour and caveats

- Jobs are processed one at a time in ascending folder-name order. A job is
  picked up only if `request.txt` exists and `status.txt` does not.
- Expert names must match `[A-Za-z0-9_-]+`; invalid requests get an `error`
  status and are skipped.
- MetaEditor writes its `/log` file in **UTF-16LE with BOM**. The watcher
  copies `compile_raw.log` to `compile.log` as-is; the Android app decodes it.
  If PowerShell is present the watcher also reads the error count; otherwise
  it relies on MetaEditor's exit code and the produced `.ex5`.
- Backtests need the terminal closed: the watcher runs
  `taskkill /IM terminal64.exe /F` before starting the tester. **Unsaved
  charts/terminal state are lost.** `ShutdownTerminal=1` closes the tester
  afterwards. With `RESTART_TERMINAL=1` a fresh terminal window is opened
  (your EA/charts are not reattached automatically).
- `report.html` is requested at the full job path in `tester.ini`. Some
  builds/installs ignore custom report paths or fail in Wine; then the watcher
  reports `error` with "backtest finished without report".
- `start /wait` is expected to wait for the process; in Wine it usually does,
  but the watcher also checks whether `report.html` exists rather than
  trusting only the exit code.
- Keep all paths quoted (they are in the scripts), but avoid `%`, `&` and `!`
  in the shared folder / job path if possible.
- The watcher writes ASCII only. Do not use non-ASCII in `request.txt` or
  `inputs.txt`.
