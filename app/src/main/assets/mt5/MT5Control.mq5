//+------------------------------------------------------------------+
//|                                                  MT5Control.mq5  |
//|              MT5 Lab - control bridge, Expert Advisor side (v1)  |
//|                                                                  |
//|  Reports account / position state to a local HTTP bridge and     |
//|  applies control commands: pause entries, kill switch, close all.|
//|                                                                  |
//|  IMPORTANT - WebRequest permission:                              |
//|  Tools -> Options -> Expert Advisors ->                          |
//|  "Allow WebRequest for listed URL" and add the bridge ORIGIN,    |
//|  e.g.  https://crimsondesk-relay.onrender.com                    |
//|  The Android app writes this allowlist into the terminal's       |
//|  config/common.ini on the next launch, so manual entry is only   |
//|  needed if the EA still logs error 4014.                         |
//|  InpAuthToken must hold the relay's BRIDGE_TOKEN: it is sent as  |
//|  X-API-Key on every request. Loopback (no token) still works.    |
//|  Without this, every WebRequest() call fails with error 4014     |
//|  and the EA will only trade locally (no reporting, no commands). |
//|                                                                  |
//|  See ../PROTOCOL.md for the wire contract and ./README.md for    |
//|  install steps, inputs and control semantics.                    |
//+------------------------------------------------------------------+
#property copyright   "MT5 Lab"
#property version     "1.13"
#property description "MT5Control - reports state to a local HTTP bridge and applies pause / kill switch / close-all commands."

#include <Trade\Trade.mqh>

//--- protocol / build constants -------------------------------------
#define EA_NAME          "MT5Control"
#define EA_VERSION       "1.1.3"
#define SCHEMA_VERSION   1
#define WEB_TIMEOUT_MS   500     // WebRequest timeout, must stay short
#define MAX_EVENTS       20      // protocol: max events per state batch
#define DEVIATION_POINTS 20      // slippage tolerance for market orders
#define NET_PRINT_MS     10000   // min gap between network prints (ms)
#define NET_EVENT_MS     60000   // min gap between network warn events (ms)

//--- strategy selector ----------------------------------------------
enum ENUM_STRATEGY
  {
   STRAT_TREND     = 0,   // EMA Crossover
   STRAT_BREAKOUT  = 1,   // Breakout (Donchian)
   STRAT_REVERSION = 2    // RSI Mean Reversion
  };

//--- inputs ---------------------------------------------------------
input string          InpSymbol           = "";            // Symbol (empty = chart symbol)
input ENUM_TIMEFRAMES InpTimeframe        = PERIOD_M15;    // Signal timeframe
input ENUM_STRATEGY   InpStrategy         = STRAT_TREND;   // Strategy
input int             InpFastPeriod       = 9;             // Trend EMA fast period
input int             InpSlowPeriod       = 21;            // Trend EMA slow period
input int             InpBreakoutLookback = 20;            // Breakout channel lookback
input int             InpRsiPeriod        = 14;            // Reversion RSI period
input double          InpRsiOversold      = 30.0;          // Reversion oversold level
input double          InpRsiOverbought    = 70.0;          // Reversion overbought level
input double          InpLot              = 0.01;          // Fixed lot size
input bool            InpUseRiskPercent   = false;         // Size positions by risk percent
input double          InpRiskPercent      = 0.5;           // Risk per trade (% of balance)
input int             InpStopLossPoints   = 300;           // Stop loss (points, 0 = none)
input int             InpTakeProfitPoints = 600;           // Take profit (points, 0 = none)
input int             InpMaxSpreadPoints  = 30;            // Max spread for entries (points, 0 = no limit)
input long            InpMagic            = 20261216;      // Magic number (tags this EA's positions)
input string          InpControlUrl       = "https://crimsondesk-relay.onrender.com/mt5"; // Bridge base URL (relay or http://127.0.0.1:8765)
input string          InpAuthToken        = "";             // Bridge token (relay X-API-Key; empty = loopback)
input int             InpPushSeconds      = 1;             // Push/poll interval (seconds)
input bool            InpEnableTrading    = true;          // false = report and poll only
input bool            InpKronosBias        = false;         // Require Kronos AI forecast filter on new entries
input double          InpKronosMinConfidence = 55.0;       // Min Kronos confidence (%) for entries
input int             InpHistoryBars       = 500;          // OHLCV history bars exposed via /api/state (CopyRates)

//--- globals --------------------------------------------------------
CTrade   g_trade;

string   g_base_url      = "";             // InpControlUrl without trailing '/'
string   g_auth_token    = "";             // InpAuthToken trimmed (sent as X-API-Key)
string   g_symbol        = "";             // resolved trading symbol
int      g_digits        = 5;              // symbol digits
double   g_point         = 0.0;            // symbol point size
bool     g_symbol_ok     = false;          // symbol validated in OnInit

//--- chart request (updated from /api/commands "chart" object) ------
string          g_chart_symbol = "";         // requested chart symbol (default g_symbol)
ENUM_TIMEFRAMES g_chart_tf     = PERIOD_M15; // requested chart timeframe (default InpTimeframe)
int             g_chart_count  = 120;        // requested bars, clamped 1..240

int      g_h_ema_fast    = INVALID_HANDLE; // fast trend EMA handle
int      g_h_ema_slow    = INVALID_HANDLE; // slow trend EMA handle
int      g_h_rsi         = INVALID_HANDLE; // reversion RSI handle
datetime g_last_bar      = 0;              // last processed bar open time
long     g_ticks         = 0;              // OnTick counter (stats.ticks)

//--- applied control state (mirrors PROTOCOL.md) --------------------
bool     g_paused         = false;         // entries blocked, positions kept
bool     g_halted         = false;         // kill switch active
long     g_applied_seq    = 0;             // last executed close_all_seq
long     g_last_action_id = 0;             // last executed trade action id
bool     g_close_pending  = false;         // a close-all still has positions to close

//--- risk guards (updated from /api/commands) -----------------------
double   g_guard_daily_loss_pct = 0.0;
int      g_guard_max_spread_pts = 0;
int      g_guard_trailing_pts   = 0;
int      g_guard_trailing_step  = 50;

//--- last signal ----------------------------------------------------
bool     g_sig_valid  = false;
long     g_sig_ts     = 0;
string   g_sig_action = "";
string   g_sig_reason = "";
double   g_sig_price  = 0.0;

//--- Kronos AI forecast filter (from /api/commands "kronos" object) --
bool     g_kronos_valid         = false;
string   g_kronos_symbol        = "";
string   g_kronos_tf            = "";
string   g_kronos_bias          = "neutral";
double   g_kronos_confidence    = 0.0;
double   g_kronos_expected_pct  = 0.0;
long     g_kronos_generated_at  = 0;
string   g_kronos_log_state     = "";

//--- pending event queue (parallel arrays: no struct copies needed) --
long     g_ev_ts[];
string   g_ev_level[];
string   g_ev_msg[];

//--- throttling for network diagnostics -----------------------------
ulong    g_last_net_print_ms = 0;
ulong    g_last_net_event_ms = 0;
bool     g_spread_note_done  = false;      // one spread note per bar


//+------------------------------------------------------------------+
//| Strategy / handle validation helpers                             |
//+------------------------------------------------------------------+
string StrategyName()
{
   if(InpStrategy == STRAT_TREND)
      return("Trend (EMA" + IntegerToString(InpFastPeriod) + "/EMA" + IntegerToString(InpSlowPeriod) + ")");
   if(InpStrategy == STRAT_BREAKOUT)
      return("Breakout (" + IntegerToString(InpBreakoutLookback) + "-bar)");
   if(InpStrategy == STRAT_REVERSION)
      return("Mean Reversion (RSI" + IntegerToString(InpRsiPeriod) + ")");
   return("Unknown");
}


//--- chart timeframe helpers: protocol labels M1..D1 <-> ENUM_TIMEFRAMES
string TimeframeLabel(const ENUM_TIMEFRAMES tf)
{
   switch(tf)
   {
      case PERIOD_M1:  return("M1");
      case PERIOD_M5:  return("M5");
      case PERIOD_M15: return("M15");
      case PERIOD_M30: return("M30");
      case PERIOD_H1:  return("H1");
      case PERIOD_H4:  return("H4");
      case PERIOD_D1:  return("D1");
   }
   string s = EnumToString(tf);
   if(StringLen(s) > 7 && StringSubstr(s, 0, 7) == "PERIOD_")
      s = StringSubstr(s, 7);
   return(s);
}


bool ParseChartTimeframe(const string raw, ENUM_TIMEFRAMES &out)
{
   string s = raw;
   StringTrimLeft(s);
   StringTrimRight(s);
   StringToUpper(s);
   if(StringLen(s) > 7 && StringSubstr(s, 0, 7) == "PERIOD_")
      s = StringSubstr(s, 7);
   if(s == "M1")  { out = PERIOD_M1;  return(true); }
   if(s == "M5")  { out = PERIOD_M5;  return(true); }
   if(s == "M15") { out = PERIOD_M15; return(true); }
   if(s == "M30") { out = PERIOD_M30; return(true); }
   if(s == "H1")  { out = PERIOD_H1;  return(true); }
   if(s == "H4")  { out = PERIOD_H4;  return(true); }
   if(s == "D1")  { out = PERIOD_D1;  return(true); }
   return(false);
}


void ReleaseIndicatorHandles()
{
   if(g_h_ema_fast != INVALID_HANDLE)
      IndicatorRelease(g_h_ema_fast);
   if(g_h_ema_slow != INVALID_HANDLE)
      IndicatorRelease(g_h_ema_slow);
   if(g_h_rsi != INVALID_HANDLE)
      IndicatorRelease(g_h_rsi);
   g_h_ema_fast = INVALID_HANDLE;
   g_h_ema_slow = INVALID_HANDLE;
   g_h_rsi      = INVALID_HANDLE;
}


bool ValidateStrategyInputs()
{
   if(InpStrategy != STRAT_TREND && InpStrategy != STRAT_BREAKOUT && InpStrategy != STRAT_REVERSION)
   {
      Print("MT5Control: invalid InpStrategy value ", (int)InpStrategy,
            " (expected STRAT_TREND=0, STRAT_BREAKOUT=1 or STRAT_REVERSION=2). EA stopped.");
      return(false);
   }

   if(InpStrategy == STRAT_TREND)
   {
      if(InpFastPeriod <= 0 || InpSlowPeriod <= 0)
      {
         Print("MT5Control: InpFastPeriod and InpSlowPeriod must be > 0. EA stopped.");
         return(false);
      }
      if(InpFastPeriod == InpSlowPeriod)
      {
         Print("MT5Control: InpFastPeriod and InpSlowPeriod must differ (both are ",
               InpFastPeriod, "). EA stopped.");
         return(false);
      }
   }
   else if(InpStrategy == STRAT_BREAKOUT)
   {
      if(InpBreakoutLookback < 2)
      {
         Print("MT5Control: InpBreakoutLookback must be >= 2. EA stopped.");
         return(false);
      }
   }
   else if(InpStrategy == STRAT_REVERSION)
   {
      if(InpRsiPeriod < 2)
      {
         Print("MT5Control: InpRsiPeriod must be >= 2. EA stopped.");
         return(false);
      }
      if(!(InpRsiOversold > 0.0 && InpRsiOversold < InpRsiOverbought && InpRsiOverbought < 100.0))
      {
         Print("MT5Control: RSI levels must satisfy 0 < InpRsiOversold < InpRsiOverbought < 100 (got ",
               DoubleToString(InpRsiOversold, 1), " / ", DoubleToString(InpRsiOverbought, 1), "). EA stopped.");
         return(false);
      }
   }
   return(true);
}


//+------------------------------------------------------------------+
//| Expert initialization                                            |
//+------------------------------------------------------------------+
int OnInit()
{
   //--- base URL: trim trailing slashes so we can append paths safely
   g_base_url = InpControlUrl;
   StringTrimLeft(g_base_url);
   StringTrimRight(g_base_url);
   while(StringLen(g_base_url) > 0 && StringGetCharacter(g_base_url, StringLen(g_base_url) - 1) == '/')
      g_base_url = StringSubstr(g_base_url, 0, StringLen(g_base_url) - 1);

   if(StringLen(g_base_url) == 0)
   {
      Print("MT5Control: InpControlUrl is empty. Set it to the relay base URL ",
            "(https://crimsondesk-relay.onrender.com/mt5) or the loopback bridge ",
            "(http://127.0.0.1:8765)");
      return(INIT_PARAMETERS_INCORRECT);
   }

   //--- bridge token: trimmed, never printed. Empty means loopback / open bridge.
   g_auth_token = InpAuthToken;
   StringTrimLeft(g_auth_token);
   StringTrimRight(g_auth_token);

   //--- strategy input validation (fail before creating any handles)
   if(!ValidateStrategyInputs())
      return(INIT_PARAMETERS_INCORRECT);

   //--- resolve and validate the symbol (broker names differ: suffixes,
   //--- Deriv "frxEURUSD", synthetic indices, ...)
   string want = InpSymbol;
   StringTrimLeft(want);
   StringTrimRight(want);
   if(StringLen(want) == 0)
      want = _Symbol;

   if(!SymbolSelect(want, true))
   {
      Print("MT5Control: symbol '", want, "' is not available on this account/server. ",
            "Open the Market Watch window and copy the EXACT broker symbol name ",
            "(suffixes like EURUSD.a, or names like frxEURUSD, are common). EA stopped.");
      return(INIT_PARAMETERS_INCORRECT);
   }
   if(SymbolInfoDouble(want, SYMBOL_POINT) <= 0.0 || SymbolInfoInteger(want, SYMBOL_DIGITS) <= 0)
   {
      Print("MT5Control: symbol '", want, "' has no valid point/digits data (market not ready?). EA stopped.");
      return(INIT_PARAMETERS_INCORRECT);
   }

   g_symbol    = want;
   g_digits    = (int)SymbolInfoInteger(g_symbol, SYMBOL_DIGITS);
   g_point     = SymbolInfoDouble(g_symbol, SYMBOL_POINT);

   //--- chart default: EA symbol + strategy timeframe, 120 bars
   g_chart_symbol = g_symbol;
   g_chart_tf     = (InpTimeframe == PERIOD_CURRENT) ? (ENUM_TIMEFRAMES)_Period : InpTimeframe;
   g_chart_count  = 120;

   //--- config sanity (fail loudly instead of trading with bad sizes)
   if(InpMagic <= 0)
   {
      Print("MT5Control: InpMagic must be a positive number (0 collides with manual trades). EA stopped.");
      return(INIT_PARAMETERS_INCORRECT);
   }
   if(!InpUseRiskPercent && InpLot <= 0.0)
   {
      Print("MT5Control: InpLot must be > 0 when InpUseRiskPercent=false. EA stopped.");
      return(INIT_PARAMETERS_INCORRECT);
   }
   if(InpUseRiskPercent && (InpRiskPercent <= 0.0 || InpRiskPercent > 100.0))
   {
      Print("MT5Control: InpRiskPercent must be in (0, 100]. EA stopped.");
      return(INIT_PARAMETERS_INCORRECT);
   }
   if(InpStopLossPoints <= 0)
      Print("MT5Control: WARNING - InpStopLossPoints=", InpStopLossPoints, " -> orders are sent without a stop loss.");

   //--- trade object
   g_trade.SetExpertMagicNumber((ulong)InpMagic);
   g_trade.SetDeviationInPoints((ulong)DEVIATION_POINTS);
   g_trade.SetTypeFillingBySymbol(g_symbol);   // picks FOK/IOC/RETURN from SYMBOL_FILLING_MODE
   g_trade.SetAsyncMode(false);
   g_trade.LogLevel(LOG_LEVEL_ERRORS);         // keep the journal quiet on expected failures

   //--- indicator handles (only for the selected strategy)
   if(InpStrategy == STRAT_TREND)
   {
      g_h_ema_fast = iMA(g_symbol, InpTimeframe, InpFastPeriod, 0, MODE_EMA, PRICE_CLOSE);
      g_h_ema_slow = iMA(g_symbol, InpTimeframe, InpSlowPeriod, 0, MODE_EMA, PRICE_CLOSE);
      if(g_h_ema_fast == INVALID_HANDLE || g_h_ema_slow == INVALID_HANDLE)
      {
         Print("MT5Control: failed to create EMA handles (error ", GetLastError(), "). EA stopped.");
         ReleaseIndicatorHandles();
         return(INIT_FAILED);
      }
   }
   else if(InpStrategy == STRAT_REVERSION)
   {
      g_h_rsi = iRSI(g_symbol, InpTimeframe, InpRsiPeriod, PRICE_CLOSE);
      if(g_h_rsi == INVALID_HANDLE)
      {
         Print("MT5Control: failed to create RSI handle (error ", GetLastError(), "). EA stopped.");
         ReleaseIndicatorHandles();
         return(INIT_FAILED);
      }
   }

   //--- restore the last applied close-all sequence and action id from the terminal's
   //--- global variables so a restart does not re-run old commands
   g_applied_seq    = LoadAppliedSeq();
   g_last_action_id = LoadLastActionId();

   //--- seed the bar tracker: never trade on the bar we were attached to
   g_last_bar = iTime(g_symbol, InpTimeframe, 0);

   //--- timer drives push/poll (network); OnTick drives trading
   int secs = (int)MathMax(1.0, (double)InpPushSeconds);
   if(!EventSetTimer(secs))
   {
      Print("MT5Control: EventSetTimer(", secs, ") failed (error ", GetLastError(), "). EA stopped.");
      ReleaseIndicatorHandles();
      return(INIT_FAILED);
   }
   g_symbol_ok = true;

   //--- start-up event + journal summary
   AddEvent("info", "EA started: " + g_symbol + " " + EnumToString(InpTimeframe) +
                    " strategy=" + StrategyName() +
                    " v" + EA_VERSION + " server=" + AccountInfoString(ACCOUNT_SERVER));

   Print("MT5Control v", EA_VERSION, " started | symbol=", g_symbol,
         " tf=", EnumToString(InpTimeframe), " strategy=", StrategyName(), " magic=", InpMagic,
         " push=", secs, "s url=", g_base_url);
   Print("MT5Control: account ", AccountInfoInteger(ACCOUNT_LOGIN),
         " on ", AccountInfoString(ACCOUNT_SERVER),
         " currency=", AccountInfoString(ACCOUNT_CURRENCY));
   if(!InpEnableTrading)
      Print("MT5Control: InpEnableTrading=false -> new entries disabled; kill-switch/close-all commands still close positions.");
   Print("MT5Control: make sure the ORIGIN of '", g_base_url,
         "' is listed under Tools > Options > Expert Advisors > Allow WebRequest for listed URL.");
   Print("MT5Control: bridge token ", (StringLen(g_auth_token) > 0 ? "set" : "empty"),
         " -> X-API-Key header ", (StringLen(g_auth_token) > 0 ? "sent" : "omitted"));

   return(INIT_SUCCEEDED);
}


//+------------------------------------------------------------------+
//| Expert deinitialization                                          |
//+------------------------------------------------------------------+
void OnDeinit(const int reason)
{
   EventKillTimer();

   ReleaseIndicatorHandles();

   //--- best effort final state push (short timeout inside HttpRequestRaw)
   if(g_symbol_ok)
   {
      string body = BuildStateJson();
      string resp = "";
      int code = HttpRequestRaw("POST", g_base_url + "/api/state", body, resp);
      Print("MT5Control: final state push -> HTTP ", code);
   }

   Print("MT5Control stopped (reason=", reason, ") ticks=", g_ticks,
         " applied_close_all_seq=", g_applied_seq,
         " paused=", BoolStr(g_paused), " halted=", BoolStr(g_halted));
}


//+------------------------------------------------------------------+
//| Tick - trading logic only, no network calls                      |
//+------------------------------------------------------------------+
void OnTick()
{
   g_ticks++;

   if(!g_symbol_ok)
      return;

   //--- keep retrying an incomplete close-all (kill switch / close_all_seq)
   if(g_close_pending)
      TryCloseAllEaPositions(false);

   //--- enforce trailing stop & daily loss limit
   EnforceGuards();

   //--- signal evaluation happens on new closed bars only
   datetime bar_time = iTime(g_symbol, InpTimeframe, 0);
   if(bar_time == 0)
      return;
   if(g_last_bar == 0)
   {
      g_last_bar = bar_time;
      return;
   }
   if(bar_time == g_last_bar)
      return;

   g_last_bar         = bar_time;
   g_spread_note_done = false;

   EvaluateSignal();
}


//+------------------------------------------------------------------+
//| Timer - push state, then poll commands                           |
//+------------------------------------------------------------------+
void OnTimer()
{
   ControlCycle();
}


//+------------------------------------------------------------------+
//| One push/poll cycle                                              |
//+------------------------------------------------------------------+
void ControlCycle()
{
   if(!g_symbol_ok)
      return;

   //--- finish a pending close before reporting, so the push shows reality
   if(g_close_pending)
      TryCloseAllEaPositions(false);

   EnforceGuards();

   PushState();

   //--- poll even when the push failed (protocol allows independent poll)
   PollCommands();
}


//+------------------------------------------------------------------+
//| POST /api/state. Clears the event queue only on a real "ok"      |
//+------------------------------------------------------------------+
bool PushState()
{
   string body = BuildStateJson();
   string resp = "";

   int code = HttpRequestRaw("POST", g_base_url + "/api/state", body, resp);
   if(code == 200 && PushAcknowledged(resp))
   {
      ClearEvents();   // acknowledged by the app
      return(true);
   }

   if(code != -1)
      NetWarn("state push returned HTTP " + IntegerToString(code) + " body=" + Shorten(resp, 120));

   return(false);
}


//+------------------------------------------------------------------+
//| True when the state body is the app's 200 {"ok":true} reply      |
//| (whitespace tolerant; also accepts a bare "ok" body).            |
//+------------------------------------------------------------------+
bool PushAcknowledged(const string resp)
{
   string r = resp;
   StringReplace(r, " ", "");
   StringReplace(r, "\t", "");
   StringReplace(r, "\r", "");
   StringReplace(r, "\n", "");
   if(r == "ok")
      return(true);
   return(StringFind(r, "\"ok\":true") >= 0);
}


//+------------------------------------------------------------------+
//| GET /api/commands                                                |
//+------------------------------------------------------------------+
void PollCommands()
{
   string resp = "";
   int code = HttpRequestRaw("GET", g_base_url + "/api/commands", "", resp);
   if(code != 200)
   {
      //--- keep the last applied control state on any failure
      if(code != -1)
         NetWarn("commands poll returned HTTP " + IntegerToString(code));
      return;
   }
   ApplyCommands(resp);
}


//+------------------------------------------------------------------+
//| Apply commands in the documented order:                          |
//| 1) kill_switch true   -> halt + close all                        |
//| 2) kill_switch false  -> clear halt                              |
//| 3) pause_entries      -> block entries only                      |
//| 4) close_all_seq      -> close once, store applied sequence      |
//+------------------------------------------------------------------+
void ApplyCommands(const string json)
{
   if(StringLen(json) == 0)
      return;

   bool bv = false;
   long lv = 0;
   bool new_close_request = false;

   //--- 1) + 2) kill switch
   if(JsonGetBool(json, "kill_switch", bv))
   {
      if(bv)
      {
         if(!g_halted)
         {
            g_halted          = true;
            g_close_pending   = true;
            new_close_request = true;
            AddEvent("warn", "kill_switch ON: closing all EA positions, entries blocked");
         }
         else if(!g_close_pending && CountEaPositions() > 0)
         {
            //--- halted already, but an EA position is still present
            g_close_pending   = true;
            new_close_request = true;
         }
      }
      else if(g_halted)
      {
         g_halted = false;
         AddEvent("info", "kill_switch OFF: halt cleared");
      }
   }

   //--- 3) pause entries (does not close anything)
   if(JsonGetBool(json, "pause_entries", bv))
   {
      if(bv != g_paused)
      {
         g_paused = bv;
         AddEvent("info", bv ? "entries paused" : "entries resumed");
      }
   }

   //--- 4) close-all sequence
   if(JsonGetLong(json, "close_all_seq", lv))
   {
      if(lv > g_applied_seq)
      {
         g_applied_seq     = lv;
         g_close_pending   = true;
         new_close_request = true;
         SaveAppliedSeq(lv);
         AddEvent("warn", "close_all request seq " + IntegerToString(lv));
      }
   }

   //--- act on any pending close. Failures are only reported for a
   //--- fresh request or when progress is made (see TryCloseAllEaPositions).
   if(g_close_pending)
      TryCloseAllEaPositions(new_close_request);

   //--- 5) risk guards
   string guards_block = "";
   if(JsonExtractBlock(json, "guards", '{', '}', guards_block))
   {
      double dv = 0.0;
      long gv = 0;
      if(JsonGetDouble(guards_block, "daily_loss_pct", dv))
         g_guard_daily_loss_pct = MathMax(0.0, dv);
      if(JsonGetLong(guards_block, "max_spread_pts", gv))
         g_guard_max_spread_pts = (int)MathMax(0, (int)gv);
      if(JsonGetLong(guards_block, "trailing_pts", gv))
         g_guard_trailing_pts = (int)MathMax(0, (int)gv);
      if(JsonGetLong(guards_block, "trailing_step", gv))
         g_guard_trailing_step = (int)MathMax(1, (int)gv);
   }

   //--- 5b) chart request (symbol / timeframe / count for /api/state bars)
   string chart_block = "";
   if(JsonExtractBlock(json, "chart", '{', '}', chart_block))
   {
      string csym = "";
      if(JsonGetString(chart_block, "symbol", csym))
      {
         StringTrimLeft(csym);
         StringTrimRight(csym);
         if(StringLen(csym) > 0)
         {
            //--- make sure the broker symbol is selected; ignore failures
            if(csym == g_chart_symbol)
               SymbolSelect(csym, true);
            else if(SymbolSelect(csym, true))
               g_chart_symbol = csym;
         }
      }
      string ctf = "";
      if(JsonGetString(chart_block, "timeframe", ctf))
      {
         ENUM_TIMEFRAMES parsed_tf = PERIOD_CURRENT;
         if(ParseChartTimeframe(ctf, parsed_tf))
            g_chart_tf = parsed_tf;
      }
      long ccnt = 0;
      if(JsonGetLong(chart_block, "count", ccnt))
      {
         if(ccnt < 1)   ccnt = 1;
         if(ccnt > 240) ccnt = 240;
         g_chart_count = (int)ccnt;
      }
   }

   //--- 5c) Kronos AI forecast summary. Missing/null/malformed keeps the
   //--- last forecast; freshness is evaluated at entry time.
   string kronos_block = "";
   if(JsonExtractBlock(json, "kronos", '{', '}', kronos_block))
   {
      string ksym = "";
      string ktf  = "";
      string kbias = "";
      long   kgenerated = 0;
      if(JsonGetString(kronos_block, "symbol", ksym) &&
         JsonGetString(kronos_block, "timeframe", ktf) &&
         JsonGetString(kronos_block, "bias", kbias) &&
         JsonGetLong(kronos_block, "generated_at", kgenerated))
      {
         StringTrimLeft(ksym);
         StringTrimRight(ksym);
         StringTrimLeft(ktf);
         StringTrimRight(ktf);
         StringToUpper(ktf);
         StringTrimLeft(kbias);
         StringTrimRight(kbias);
         StringToLower(kbias);
         if(StringLen(ksym) > 0 && kgenerated > 0 &&
            (kbias == "bullish" || kbias == "bearish" || kbias == "neutral"))
         {
            double kconf = 0.0;
            double kexp  = 0.0;
            JsonGetDouble(kronos_block, "confidence", kconf);
            JsonGetDouble(kronos_block, "expected_change_pct", kexp);
            g_kronos_valid        = true;
            g_kronos_symbol       = ksym;
            g_kronos_tf           = ktf;
            g_kronos_bias         = kbias;
            g_kronos_confidence   = kconf;
            g_kronos_expected_pct = kexp;
            g_kronos_generated_at = kgenerated;
         }
      }
   }

   //--- 6) trade actions array
   string actions_arr = "";
   if(JsonExtractBlock(json, "actions", '[', ']', actions_arr))
   {
      ProcessActionsArray(actions_arr);
   }
}


//+------------------------------------------------------------------+
//| Raw HTTP call. Returns HTTP status code or -1 on transport error |
//+------------------------------------------------------------------+
int HttpRequestRaw(const string method, const string url, const string body, string &response)
{
   response = "";

   char   data[];        // request body (empty for GET), WebRequest wants char[]
   char   result[];      // response body, WebRequest wants char[]
   uchar  raw_body[];    // StringToCharArray wants uchar[]
   uchar  raw_result[];  // CharArrayToString wants uchar[]
   string headers = "";  // request headers, filled with response headers
   string hdr     = "Content-Type: application/json\r\n";

   //--- relay auth: X-API-Key is required on /mt5/* when a token is configured.
   //--- Every header must be CRLF-terminated; the loopback bridge ignores it.
   if(StringLen(g_auth_token) > 0)
      hdr += "X-API-Key: " + g_auth_token + "\r\n";

   if(method == "POST")
   {
      int len = StringToCharArray(body, raw_body, 0, WHOLE_ARRAY, CP_UTF8);
      //--- StringToCharArray includes the terminating zero; drop it
      int n = (len > 1) ? len - 1 : 0;
      ArrayResize(data, n);
      for(int i = 0; i < n; i++)
         data[i] = (char)raw_body[i];
   }

   ResetLastError();
   int code = WebRequest(method, url, hdr, WEB_TIMEOUT_MS, data, result, headers);
   if(code == -1)
   {
      NetFailure(GetLastError());
      return(-1);
   }

   int rlen = ArraySize(result);
   ArrayResize(raw_result, rlen);
   for(int i = 0; i < rlen; i++)
      raw_result[i] = (uchar)result[i];
   response = CharArrayToString(raw_result, 0, WHOLE_ARRAY, CP_UTF8);
   return(code);
}


//+------------------------------------------------------------------+
//| Rate-limited transport failure report                            |
//+------------------------------------------------------------------+
void NetFailure(const int err)
{
   ulong now = GetTickCount64();

   if(g_last_net_print_ms == 0 || now - g_last_net_print_ms >= NET_PRINT_MS)
   {
      g_last_net_print_ms = now;
      Print("MT5Control: WebRequest failed (error ", err, "). Bridge running? URL '",
            g_base_url, "' allowed in Tools > Options > Expert Advisors?");
      if(err == 4014)
      {
         Print("MT5Control: error 4014 = WebRequest not allowlisted. Add the ORIGIN '",
               "https://crimsondesk-relay.onrender.com' (relay) or 'http://127.0.0.1:8765' ",
               "(loopback) under Tools > Options > Expert Advisors > Allow WebRequest for listed URL",
               " (the Android app auto-fixes this on the next terminal launch).");
         Print("MT5Control: InpControlUrl is currently '", g_base_url,
               "'. For the relay it must be https://crimsondesk-relay.onrender.com/mt5");
      }
      if(err == 401)
         Print("MT5Control: error 401 = relay rejected the bridge token. Set InpAuthToken ",
               "to the app's BRIDGE_TOKEN (Desk > Agent access).");
   }

   if(g_last_net_event_ms == 0 || now - g_last_net_event_ms >= NET_EVENT_MS)
   {
      g_last_net_event_ms = now;
      AddEvent("warn", "bridge unreachable (WebRequest error " + IntegerToString((long)err) + ")");
   }
}


//+------------------------------------------------------------------+
//| Rate-limited non-fatal network warning                           |
//+------------------------------------------------------------------+
void NetWarn(const string msg)
{
   ulong now = GetTickCount64();
   if(g_last_net_print_ms == 0 || now - g_last_net_print_ms >= NET_PRINT_MS)
   {
      g_last_net_print_ms = now;
      Print("MT5Control: ", msg);
   }
}


//+------------------------------------------------------------------+
//| May we open a new position right now?                            |
//+------------------------------------------------------------------+
bool TradingAllowed()
{
   if(!InpEnableTrading)   return(false);   // report-only mode
   if(g_halted)            return(false);   // kill switch
   if(g_paused)            return(false);   // pause_entries
   if(g_close_pending)     return(false);   // do not fight an unfinished close-all
   return(true);
}


//+------------------------------------------------------------------+
//| Human readable reason for a blocked entry (events only)          |
//+------------------------------------------------------------------+
string BlockReason()
{
   if(!InpEnableTrading) return("trading disabled (InpEnableTrading=false)");
   if(g_halted)          return("halted by kill_switch");
   if(g_paused)          return("entries paused");
   if(g_close_pending)   return("close-all still pending");
   return("");
}


//+------------------------------------------------------------------+
//| Count positions owned by this EA (magic match, any symbol)       |
//+------------------------------------------------------------------+
int CountEaPositions()
{
   int n     = 0;
   int total = PositionsTotal();

   for(int i = 0; i < total; i++)
   {
      ulong ticket = PositionGetTicket(i);   // also selects the position
      if(ticket == 0)
         continue;
      if((long)PositionGetInteger(POSITION_MAGIC) == InpMagic)
         n++;
   }
   return(n);
}


//+------------------------------------------------------------------+
//| Success requires both the library check and a successful server  |
//| retcode (CTrade's bool alone only validates basic structures).    |
//+------------------------------------------------------------------+
bool TradeExecuted(const bool ok, const uint rc)
{
   if(!ok)
      return(false);
   return(rc == TRADE_RETCODE_DONE || rc == TRADE_RETCODE_DONE_PARTIAL);
}


//+------------------------------------------------------------------+
//| Close every position of this magic. Returns true when flat.      |
//| Iterates downwards because the position list shifts on close.    |
//|                                                                  |
//| announce=true logs failures on this call (a fresh close request);|
//| announce=false only logs progress (positions actually closed),   |
//| so retries of a stuck close do not flood the event queue.        |
//+------------------------------------------------------------------+
bool TryCloseAllEaPositions(const bool announce)
{
   if(CountEaPositions() == 0)
   {
      g_close_pending = false;
      return(true);
   }

   int closed = 0;
   int failed = 0;

   for(int i = PositionsTotal() - 1; i >= 0; i--)
   {
      ulong ticket = PositionGetTicket(i);
      if(ticket == 0)
         continue;
      if((long)PositionGetInteger(POSITION_MAGIC) != InpMagic)
         continue;

      bool ok = g_trade.PositionClose(ticket);
      uint rc = g_trade.ResultRetcode();
      if(TradeExecuted(ok, rc))
      {
         closed++;
      }
      else
      {
         failed++;
         if(announce && failed <= 3)
            AddEvent("warn", "close failed ticket " + IntegerToString((long)ticket) +
                             " retcode " + IntegerToString((long)rc));
      }
   }

   if(closed > 0)
      AddEvent("info", "closed " + IntegerToString(closed) + " EA position(s)");

   //--- trust the live position list, not just the return codes
   int remaining = CountEaPositions();
   g_close_pending = (remaining > 0);

   if(remaining > 0 && (announce || closed > 0))
      AddEvent("warn", "close-all incomplete: " + IntegerToString((long)remaining) +
                       " position(s) left, retrying");

   return(!g_close_pending);
}


//+------------------------------------------------------------------+
//| Kronos AI forecast bias filter (entry hook only)                 |
//+------------------------------------------------------------------+
long KronosTfPeriodSeconds(const string tf)
{
   if(tf == "M1")  return(60);
   if(tf == "M5")  return(300);
   if(tf == "M15") return(900);
   if(tf == "M30") return(1800);
   if(tf == "H1")  return(3600);
   if(tf == "H4")  return(14400);
   if(tf == "D1")  return(86400);
   return((long)PeriodSeconds(InpTimeframe));
}


long KronosFreshnessLimitMs()
{
   long periodMs   = KronosTfPeriodSeconds(g_kronos_tf) * 1000;
   long limit      = 2 * periodMs;
   long threeHours = 3 * 3600 * 1000;
   long cap        = 24 * 3600 * 1000;
   if(limit < threeHours) limit = threeHours;
   if(limit > cap)        limit = cap;
   return(limit);
}


bool KronosSymbolMatches()
{
   if(StringLen(g_symbol) == 0 || StringLen(g_kronos_symbol) == 0)
      return(false);
   return(StringCompare(g_kronos_symbol, g_symbol, false) == 0);
}


string KronosEaTimeframe()
{
   ENUM_TIMEFRAMES tf = (InpTimeframe == PERIOD_CURRENT) ? (ENUM_TIMEFRAMES)_Period : InpTimeframe;
   return(TimeframeLabel(tf));
}


bool KronosTimeframeMatches()
{
   if(StringLen(g_kronos_tf) == 0)
      return(false);
   return(StringCompare(g_kronos_tf, KronosEaTimeframe(), false) == 0);
}


bool KronosForecastFresh()
{
   if(!g_kronos_valid || g_kronos_generated_at <= 0)
      return(false);
   if(!KronosSymbolMatches())
      return(false);
   if(!KronosTimeframeMatches())
      return(false);
   long age = EpochMsNow() - g_kronos_generated_at;
   if(age < 0)
      age = 0;
   return(age <= KronosFreshnessLimitMs());
}


string KronosFilterState()
{
   if(!InpKronosBias)
      return("disabled");
   if(!g_kronos_valid)
      return("blocked:no_forecast");
   if(!KronosSymbolMatches())
      return("blocked:symbol_mismatch:" + g_kronos_symbol);
   if(!KronosTimeframeMatches())
      return("blocked:timeframe_mismatch:" + g_kronos_tf);
   if(!KronosForecastFresh())
      return("blocked:stale");
   if(g_kronos_confidence * 100.0 < InpKronosMinConfidence)
      return("blocked:low_confidence");
   if(g_kronos_bias == "bullish")
      return("blocked:sell_bias_bullish");
   if(g_kronos_bias == "bearish")
      return("blocked:buy_bias_bearish");
   return("allow");
}


string KronosBlockedSide()
{
   if(!InpKronosBias || !KronosForecastFresh())
      return("none");
   if(g_kronos_bias == "bullish") return("sell");
   if(g_kronos_bias == "bearish") return("buy");
   return("none");
}


bool KronosAllowsEntry(const bool is_buy)
{
   string state = KronosFilterState();
   if(state != g_kronos_log_state)
   {
      g_kronos_log_state = state;
      if(state == "disabled" || state == "allow")
         Print("MT5Control: Kronos filter ", state,
               " | bias=", g_kronos_bias,
               " conf=", DoubleToString(g_kronos_confidence * 100.0, 1), "%",
               " symbol=", g_kronos_symbol,
               " tf=", g_kronos_tf,
               " ea_tf=", KronosEaTimeframe(),
               " age_ms=", IntegerToString(EpochMsNow() - g_kronos_generated_at));
      else
         Print("MT5Control: Kronos filter ", state,
               " | entry side=", (is_buy ? "buy" : "sell"),
               " bias=", (g_kronos_valid ? g_kronos_bias : "none"),
               " conf=", DoubleToString(g_kronos_confidence * 100.0, 1), "%",
               " forecast_symbol=", (StringLen(g_kronos_symbol) > 0 ? g_kronos_symbol : "none"),
               " forecast_tf=", (StringLen(g_kronos_tf) > 0 ? g_kronos_tf : "none"),
               " ea_symbol=", g_symbol,
               " ea_tf=", KronosEaTimeframe(),
               " age_ms=", IntegerToString(EpochMsNow() - g_kronos_generated_at));
   }
   if(!InpKronosBias) return(true);
   if(!g_kronos_valid) return(false);
   if(!KronosSymbolMatches()) return(false);
   if(!KronosTimeframeMatches()) return(false);
   if(!KronosForecastFresh()) return(false);
   if(g_kronos_confidence * 100.0 < InpKronosMinConfidence) return(false);
   if(g_kronos_bias == "bullish" && !is_buy) return(false);
   if(g_kronos_bias == "bearish" && is_buy) return(false);
   return(true);
}


//+------------------------------------------------------------------+
//| Strategy dispatch on closed bars.                               |
//| All strategies are flat-only - no pyramiding, hedging/reversal.  |
//+------------------------------------------------------------------+
void EvaluateSignal()
{
   bool   has_signal = false;
   bool   is_buy     = false;
   string reason     = "";

   if(InpStrategy == STRAT_TREND)
   {
      double fast[];
      double slow[];
      ArraySetAsSeries(fast, true);
      ArraySetAsSeries(slow, true);

      //--- index 0 = forming bar, 1 = last closed bar, 2 = one before that
      int got_fast = CopyBuffer(g_h_ema_fast, 0, 0, 3, fast);
      int got_slow = CopyBuffer(g_h_ema_slow, 0, 0, 3, slow);
      if(got_fast < 3 || got_slow < 3)
         return;   // indicator not ready yet

      bool cross_up   = (fast[2] <= slow[2] && fast[1] > slow[1]);
      bool cross_down = (fast[2] >= slow[2] && fast[1] < slow[1]);
      if(cross_up || cross_down)
      {
         has_signal = true;
         is_buy     = cross_up;
         reason     = "EMA" + IntegerToString(InpFastPeriod) +
                      (cross_up ? " crossed above EMA" : " crossed below EMA") +
                      IntegerToString(InpSlowPeriod);
      }
   }
   else if(InpStrategy == STRAT_BREAKOUT)
   {
      int need = InpBreakoutLookback + 2;
      double highs[];
      double lows[];
      double closes[];
      ArraySetAsSeries(highs, true);
      ArraySetAsSeries(lows, true);
      ArraySetAsSeries(closes, true);

      int got_high  = CopyHigh(g_symbol, InpTimeframe, 0, need, highs);
      int got_low   = CopyLow(g_symbol, InpTimeframe, 0, need, lows);
      int got_close = CopyClose(g_symbol, InpTimeframe, 0, need, closes);
      if(got_high < need || got_low < need || got_close < need)
         return;   // history not ready yet

      //--- Donchian channel from closed bars 2..lookback+1
      double highest = highs[2];
      double lowest  = lows[2];
      for(int i = 3; i <= InpBreakoutLookback + 1; i++)
      {
         if(highs[i] > highest) highest = highs[i];
         if(lows[i] < lowest)   lowest  = lows[i];
      }

      bool broke_up   = (closes[1] > highest);
      bool broke_down = (closes[1] < lowest);
      if(broke_up || broke_down)
      {
         has_signal = true;
         is_buy     = broke_up;
         reason     = IntegerToString(InpBreakoutLookback) + "-bar breakout " +
                      (broke_up ? "high" : "low");
      }
   }
   else if(InpStrategy == STRAT_REVERSION)
   {
      double rsi[];
      ArraySetAsSeries(rsi, true);
      int got_rsi = CopyBuffer(g_h_rsi, 0, 0, 3, rsi);
      if(got_rsi < 3)
         return;   // indicator not ready yet

      bool cross_up   = (rsi[2] < InpRsiOversold && rsi[1] >= InpRsiOversold);
      bool cross_down = (rsi[2] > InpRsiOverbought && rsi[1] <= InpRsiOverbought);
      if(cross_up || cross_down)
      {
         has_signal = true;
         is_buy     = cross_up;
         reason     = "RSI" + IntegerToString(InpRsiPeriod) +
                      (cross_up ? " recovered above " : " dropped below ") +
                      DoubleToString(cross_up ? InpRsiOversold : InpRsiOverbought, 1);
      }
   }

   if(!has_signal)
      return;

   string action = is_buy ? "buy" : "sell";
   double ref_price = is_buy ? SymbolInfoDouble(g_symbol, SYMBOL_ASK)
                             : SymbolInfoDouble(g_symbol, SYMBOL_BID);

   g_sig_valid  = true;
   g_sig_ts     = EpochMsNow();
   g_sig_action = action;
   g_sig_reason = reason;
   g_sig_price  = ref_price;

   AddEvent("info", "signal " + action + ": " + reason +
                    " @ " + DoubleToString(ref_price, g_digits));

   if(!TradingAllowed())
   {
      AddEvent("info", "signal ignored: " + BlockReason());
      return;
   }

   //--- one position at a time
   if(CountEaPositions() > 0)
      return;

   if(!SpreadOk())
      return;

   //--- optional Kronos AI bias filter (new entries only; closes untouched)
   if(!KronosAllowsEntry(is_buy))
      return;

   OpenTrade(is_buy ? ORDER_TYPE_BUY : ORDER_TYPE_SELL);
}


//+------------------------------------------------------------------+
//| Spread filter for entries                                        |
//+------------------------------------------------------------------+
bool SpreadOk()
{
   int limit = InpMaxSpreadPoints;
   if(g_guard_max_spread_pts > 0 && (limit <= 0 || g_guard_max_spread_pts < limit))
      limit = g_guard_max_spread_pts;

   if(limit <= 0)
      return(true);   // limit disabled

   long spread = SymbolInfoInteger(g_symbol, SYMBOL_SPREAD);
   if(spread <= limit)
      return(true);

   if(!g_spread_note_done)
   {
      g_spread_note_done = true;
      AddEvent("info", "entry skipped: spread " + IntegerToString(spread) +
                       " pts > " + IntegerToString(limit));
   }
   return(false);
}


//+------------------------------------------------------------------+
//| Send a market order with SL/TP attached                          |
//+------------------------------------------------------------------+
void OpenTrade(const ENUM_ORDER_TYPE type)
{
   double price = (type == ORDER_TYPE_BUY) ? SymbolInfoDouble(g_symbol, SYMBOL_ASK)
                                           : SymbolInfoDouble(g_symbol, SYMBOL_BID);
   if(price <= 0.0)
   {
      AddEvent("warn", "order skipped: no price available");
      return;
   }

   double sl = 0.0;
   double tp = 0.0;
   BuildStops(type, price, sl, tp);

   //--- risk sizing must use the actual stop distance (after stops-level
   //--- and spread widening), not just the raw input points
   int sl_points = 0;
   if(sl > 0.0)
   {
      double dist = (type == ORDER_TYPE_BUY) ? (price - sl) : (sl - price);
      if(dist > 0.0)
         sl_points = (int)MathRound(dist / g_point);
   }

   double lot = CalcLot(sl_points);
   if(lot <= 0.0)
   {
      AddEvent("warn", "order skipped: computed lot size is 0");
      return;
   }

   bool ok   = g_trade.PositionOpen(g_symbol, type, lot, price, sl, tp, "mt5ctl");
   uint rc   = g_trade.ResultRetcode();
   bool done = TradeExecuted(ok, rc);

   if(done)
   {
      AddEvent("info", "order opened: " + (type == ORDER_TYPE_BUY ? "buy" : "sell") +
                       " " + DoubleToString(lot, 2) + " lots @ " +
                       DoubleToString(price, g_digits) + " retcode " + IntegerToString((long)rc));
      Print("MT5Control: order opened ", (type == ORDER_TYPE_BUY ? "buy" : "sell"),
            " ", DoubleToString(lot, 2), " @ ", DoubleToString(price, g_digits),
            " sl=", DoubleToString(sl, g_digits), " tp=", DoubleToString(tp, g_digits));
   }
   else
   {
      AddEvent("warn", "order failed retcode " + IntegerToString((long)rc) +
                       " (" + g_trade.ResultRetcodeDescription() + ")");
      Print("MT5Control: order failed retcode ", rc, " ", g_trade.ResultRetcodeDescription());
   }
}


//+------------------------------------------------------------------+
//| SL/TP prices from points, respecting SYMBOL_TRADE_STOPS_LEVEL    |
//+------------------------------------------------------------------+
void BuildStops(const ENUM_ORDER_TYPE type, const double price, double &sl, double &tp)
{
   sl = 0.0;
   tp = 0.0;

   if(InpStopLossPoints <= 0 && InpTakeProfitPoints <= 0)
      return;

   long   stops_level = SymbolInfoInteger(g_symbol, SYMBOL_TRADE_STOPS_LEVEL);
   long   spread      = SymbolInfoInteger(g_symbol, SYMBOL_SPREAD);
   if(stops_level < 0) stops_level = 0;
   if(spread < 0)      spread = 0;

   //--- SL is checked against the opposite quote on many brokers, so widen
   //--- it by the current spread as well; TP already benefits from spread.
   double sl_min_dist = (double)(stops_level + spread + 5) * g_point;
   double tp_min_dist = (double)(stops_level + 5) * g_point;

   if(InpStopLossPoints > 0)
   {
      double dist = MathMax((double)InpStopLossPoints * g_point, sl_min_dist);
      sl = (type == ORDER_TYPE_BUY) ? price - dist : price + dist;
      sl = NormalizeDouble(sl, g_digits);
   }

   if(InpTakeProfitPoints > 0)
   {
      double dist = MathMax((double)InpTakeProfitPoints * g_point, tp_min_dist);
      tp = (type == ORDER_TYPE_BUY) ? price + dist : price - dist;
      tp = NormalizeDouble(tp, g_digits);
   }
}


//+------------------------------------------------------------------+
//| Lot size: fixed or risk-percent based, broker-normalized         |
//+------------------------------------------------------------------+
double CalcLot(const int sl_points)
{
   double lot = InpLot;

   if(InpUseRiskPercent)
   {
      double balance   = AccountInfoDouble(ACCOUNT_BALANCE);
      double tick_val  = SymbolInfoDouble(g_symbol, SYMBOL_TRADE_TICK_VALUE);
      double tick_size = SymbolInfoDouble(g_symbol, SYMBOL_TRADE_TICK_SIZE);

      if(balance > 0.0 && tick_val > 0.0 && tick_size > 0.0 && sl_points > 0 && g_point > 0.0)
      {
         //--- money lost per 1.0 lot if the stop is hit
         double loss_per_lot = ((double)sl_points * g_point / tick_size) * tick_val;
         if(loss_per_lot > 0.0)
            lot = (balance * InpRiskPercent / 100.0) / loss_per_lot;
      }
      else
      {
         Print("MT5Control: risk sizing unavailable (no SL or balance/tick data), falling back to InpLot=",
               DoubleToString(InpLot, 2));
         lot = InpLot;
      }
   }

   return(NormalizeLot(lot));
}


//+------------------------------------------------------------------+
//| Clamp to SYMBOL_VOLUME_STEP / MIN / MAX and round to the step    |
//+------------------------------------------------------------------+
double NormalizeLot(double lot)
{
   double step = SymbolInfoDouble(g_symbol, SYMBOL_VOLUME_STEP);
   double vmin = SymbolInfoDouble(g_symbol, SYMBOL_VOLUME_MIN);
   double vmax = SymbolInfoDouble(g_symbol, SYMBOL_VOLUME_MAX);

   if(step <= 0.0) step = 0.01;
   if(vmin <= 0.0) vmin = step;
   if(vmax <= 0.0) vmax = vmin;

   if(!MathIsValidNumber(lot) || lot <= 0.0)
      return(0.0);

   lot = MathFloor(lot / step + 1e-9) * step;
   if(lot < vmin) lot = vmin;
   if(lot > vmax) lot = vmax;

   //--- decimal precision of the step (0.01 -> 2, 0.001 -> 3, 1 -> 0)
   int    digits = 0;
   double s      = step;
   while(digits < 8 && MathAbs(s - MathRound(s)) > 1e-9)
   {
      s *= 10.0;
      digits++;
   }

   return(NormalizeDouble(lot, digits));
}


//+------------------------------------------------------------------+
//| Build the full /api/state JSON object                            |
//+------------------------------------------------------------------+
string BuildStateJson()
{
   string s = "{";

   //--- schema + timestamp
   s += "\"schema\":" + IntegerToString(SCHEMA_VERSION);
   s += ",\"ts\":" + IntegerToString(EpochMsNow());

   //--- ea block
   s += ",\"ea\":{";
   s += "\"name\":\"" + Escape(EA_NAME) + "\"";
   s += ",\"version\":\"" + Escape(EA_VERSION) + "\"";
   s += ",\"symbol\":\"" + Escape(g_symbol) + "\"";
   s += ",\"timeframe\":\"" + Escape(EnumToString(InpTimeframe)) + "\"";
   s += ",\"magic\":" + IntegerToString(InpMagic);
   s += ",\"paused\":" + BoolStr(g_paused);
   s += ",\"halted\":" + BoolStr(g_halted);
   s += ",\"applied_close_all_seq\":" + IntegerToString(g_applied_seq);
   s += ",\"applied_action_id\":" + IntegerToString(g_last_action_id);
   s += "}";

   //--- account block
   s += ",\"account\":{";
   s += "\"login\":" + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN));
   s += ",\"server\":\"" + Escape(AccountInfoString(ACCOUNT_SERVER)) + "\"";
   s += ",\"currency\":\"" + Escape(AccountInfoString(ACCOUNT_CURRENCY)) + "\"";
   s += ",\"balance\":" + Num(AccountInfoDouble(ACCOUNT_BALANCE), 2);
   s += ",\"equity\":" + Num(AccountInfoDouble(ACCOUNT_EQUITY), 2);
   s += ",\"margin\":" + Num(AccountInfoDouble(ACCOUNT_MARGIN), 2);
   s += ",\"free_margin\":" + Num(AccountInfoDouble(ACCOUNT_MARGIN_FREE), 2);
   s += ",\"leverage\":" + IntegerToString(AccountInfoInteger(ACCOUNT_LEVERAGE));
   s += "}";

   //--- positions owned by this magic
   s += ",\"positions\":[";
   int written = 0;
   int total   = PositionsTotal();
   for(int i = 0; i < total; i++)
   {
      ulong ticket = PositionGetTicket(i);   // also selects the position
      if(ticket == 0)
         continue;
      if((long)PositionGetInteger(POSITION_MAGIC) != InpMagic)
         continue;

      string psym = PositionGetString(POSITION_SYMBOL);

      if(written > 0)
         s += ",";
      s += "{";
      s += "\"ticket\":" + IntegerToString((long)ticket);
      s += ",\"symbol\":\"" + Escape(psym) + "\"";
      s += ",\"type\":\"" +
           (((ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE) == POSITION_TYPE_BUY) ? "buy" : "sell") + "\"";
      s += ",\"volume\":" + VolumeStr(PositionGetDouble(POSITION_VOLUME), psym);
      s += ",\"open_price\":" + PriceStr(PositionGetDouble(POSITION_PRICE_OPEN), psym);
      s += ",\"sl\":" + PriceStr(PositionGetDouble(POSITION_SL), psym);
      s += ",\"tp\":" + PriceStr(PositionGetDouble(POSITION_TP), psym);
      s += ",\"profit\":" + Num(PositionGetDouble(POSITION_PROFIT), 2);
      s += ",\"open_time\":" +
           IntegerToString(ServerToEpochMs((datetime)PositionGetInteger(POSITION_TIME)));
      s += ",\"comment\":\"" + Escape(PositionGetString(POSITION_COMMENT)) + "\"";
      s += "}";
      written++;
   }
   s += "]";

   //--- last signal (or null before the first one)
   s += ",\"last_signal\":";
   if(g_sig_valid)
   {
      s += "{";
      s += "\"ts\":" + IntegerToString(g_sig_ts);
      s += ",\"action\":\"" + Escape(g_sig_action) + "\"";
      s += ",\"reason\":\"" + Escape(g_sig_reason) + "\"";
      s += ",\"price\":" + Num(g_sig_price, g_digits);
      s += "}";
   }
   else
   {
      s += "null";
   }

   //--- pending (unacknowledged) events, oldest first
   s += ",\"events\":[";
   int ev_count = ArraySize(g_ev_ts);
   for(int i = 0; i < ev_count; i++)
   {
      if(i > 0)
         s += ",";
      s += "{\"ts\":" + IntegerToString(g_ev_ts[i]) +
           ",\"level\":\"" + Escape(g_ev_level[i]) + "\"" +
           ",\"msg\":\"" + Escape(g_ev_msg[i]) + "\"}";
   }
   s += "]";

   //--- stats
   s += ",\"stats\":{";
   s += "\"ticks\":" + IntegerToString(g_ticks);
   s += ",\"trades_today\":" + IntegerToString(CountTradesToday());
   s += "}";

   //--- Kronos AI forecast filter state
   s += ",\"kronos\":{";
   s += "\"enabled\":" + BoolStr(InpKronosBias);
   s += ",\"bias\":\"" + Escape(g_kronos_valid ? g_kronos_bias : "none") + "\"";
   s += ",\"confidence\":" + Num(g_kronos_valid ? g_kronos_confidence : 0.0, 4);
   s += ",\"blocked_side\":\"" + KronosBlockedSide() + "\"";
   s += ",\"fresh\":" + BoolStr(KronosForecastFresh());
   s += "}";

   //--- quotes (up to 12 Market Watch symbols)
   s += BuildQuotesJson();

   //--- chart meta + bars (last g_chart_count bars of requested symbol/timeframe)
   s += BuildBarsJson();
   //--- dedicated broker OHLCV history (CopyRates on _Symbol/_Period, independent of chart request)
   s += BuildOhlcvHistoryJson();
   //--- history (last 25 closed deals)
   s += BuildHistoryJson();

   s += "}";
   return(s);
}


//+------------------------------------------------------------------+
//| Deals opened today by this EA on the configured symbol           |
//+------------------------------------------------------------------+
long CountTradesToday()
{
   MqlDateTime dt;
   TimeToStruct(TimeCurrent(), dt);
   dt.hour = 0;
   dt.min  = 0;
   dt.sec  = 0;
   datetime from = StructToTime(dt);
   datetime to   = TimeCurrent();

   if(!HistorySelect(from, to))
      return(0);

   long count = 0;
   int  deals = HistoryDealsTotal();
   for(int i = 0; i < deals; i++)
   {
      ulong ticket = HistoryDealGetTicket(i);
      if(ticket == 0)
         continue;
      if((long)HistoryDealGetInteger(ticket, DEAL_MAGIC) != InpMagic)
         continue;
      if(HistoryDealGetString(ticket, DEAL_SYMBOL) != g_symbol)
         continue;
      //--- count entries only, not exits
      if((ENUM_DEAL_ENTRY)HistoryDealGetInteger(ticket, DEAL_ENTRY) != DEAL_ENTRY_IN)
         continue;
      count++;
   }
   return(count);
}


//+------------------------------------------------------------------+
//| Event queue helpers                                              |
//+------------------------------------------------------------------+
void AddEvent(const string level, const string msg)
{
   int n = ArraySize(g_ev_ts);

   //--- protocol: keep the newest MAX_EVENTS, drop the oldest
   if(n >= MAX_EVENTS)
   {
      for(int i = 1; i < n; i++)
      {
         g_ev_ts[i - 1]    = g_ev_ts[i];
         g_ev_level[i - 1] = g_ev_level[i];
         g_ev_msg[i - 1]   = g_ev_msg[i];
      }
      n = MAX_EVENTS - 1;
      ArrayResize(g_ev_ts, n);
      ArrayResize(g_ev_level, n);
      ArrayResize(g_ev_msg, n);
   }

   ArrayResize(g_ev_ts, n + 1);
   ArrayResize(g_ev_level, n + 1);
   ArrayResize(g_ev_msg, n + 1);

   g_ev_ts[n]    = EpochMsNow();
   g_ev_level[n] = level;
   g_ev_msg[n]   = msg;
}


void ClearEvents()
{
   ArrayResize(g_ev_ts, 0);
   ArrayResize(g_ev_level, 0);
   ArrayResize(g_ev_msg, 0);
}


//+------------------------------------------------------------------+
//| Applied close-all sequence persistence (terminal global variable)|
//+------------------------------------------------------------------+
string SeqVarName()
{
   return("MT5CTL_SEQ_" + IntegerToString(InpMagic));
}


long LoadAppliedSeq()
{
   string name = SeqVarName();
   if(!GlobalVariableCheck(name))
      return(0);

   double v = GlobalVariableGet(name);
   if(!MathIsValidNumber(v) || v < 0.0)
      return(0);

   return((long)v);
}


void SaveAppliedSeq(const long seq)
{
   string name = SeqVarName();
   if(GlobalVariableSet(name, (double)seq) == 0)
      Print("MT5Control: could not persist applied_close_all_seq (error ", GetLastError(), ")");
}


//+------------------------------------------------------------------+
//| Minimal tolerant JSON field lookup                               |
//| Finds "key" : <value> and returns the raw token as a string.     |
//+------------------------------------------------------------------+
bool JsonFindKeyValue(const string json, const string key, string &value)
{
   value = "";

   string pat = "\"" + key + "\"";
   int    pos = StringFind(json, pat);
   if(pos < 0)
      return(false);

   int len = StringLen(json);
   int p   = pos + StringLen(pat);

   //--- skip whitespace before ':'
   while(p < len)
   {
      ushort c = StringGetCharacter(json, p);
      if(c == ' ' || c == '\t' || c == '\r' || c == '\n')
      {
         p++;
         continue;
      }
      break;
   }

   if(p >= len || StringGetCharacter(json, p) != ':')
      return(false);
   p++;

   //--- skip whitespace after ':'
   while(p < len)
   {
      ushort c = StringGetCharacter(json, p);
      if(c == ' ' || c == '\t' || c == '\r' || c == '\n')
      {
         p++;
         continue;
      }
      break;
   }

   if(p >= len)
      return(false);

   //--- quoted string?
   if(StringGetCharacter(json, p) == '"')
   {
      p++;
      int vstart = p;
      while(p < len && StringGetCharacter(json, p) != '"')
         p++;
      value = StringSubstr(json, vstart, p - vstart);
      return(true);
   }

   //--- bare token: true / false / 123
   int start = p;
   while(p < len)
   {
      ushort c = StringGetCharacter(json, p);
      if(c == ',' || c == '}' || c == ']' || c == ' ' || c == '\t' || c == '\r' || c == '\n')
         break;
      p++;
   }
   value = StringSubstr(json, start, p - start);
   return(StringLen(value) > 0);
}


//+------------------------------------------------------------------+
//| Read a JSON boolean. Returns false when the key is missing/bad,  |
//| so callers keep their previous state.                            |
//+------------------------------------------------------------------+
bool JsonGetBool(const string json, const string key, bool &out)
{
   string v = "";
   if(!JsonFindKeyValue(json, key, v))
      return(false);

   StringToLower(v);
   if(v == "true")
   {
      out = true;
      return(true);
   }
   if(v == "false")
   {
      out = false;
      return(true);
   }
   return(false);
}


//+------------------------------------------------------------------+
//| Read a JSON integer. Returns false when missing or not numeric.  |
//+------------------------------------------------------------------+
bool JsonGetLong(const string json, const string key, long &out)
{
   string v = "";
   if(!JsonFindKeyValue(json, key, v))
      return(false);

   StringTrimLeft(v);
   StringTrimRight(v);
   int len = StringLen(v);
   if(len == 0)
      return(false);

   for(int i = 0; i < len; i++)
   {
      ushort c = StringGetCharacter(v, i);
      bool   digit = (c >= '0' && c <= '9');
      bool   sign  = (c == '-' || c == '+') && i == 0;
      if(!digit && !sign)
         return(false);
   }

   out = StringToInteger(v);
   return(true);
}


//+------------------------------------------------------------------+
//| JSON string escaping (UTF-8 payload, control chars escaped)      |
//+------------------------------------------------------------------+
string Escape(const string src)
{
   string out = "";
   int    len = StringLen(src);

   for(int i = 0; i < len; i++)
   {
      ushort c = StringGetCharacter(src, i);
      if(c == '\\')      out += "\\\\";
      else if(c == '"')  out += "\\\"";
      else if(c == '\r') out += "\\r";
      else if(c == '\n') out += "\\n";
      else if(c == '\t') out += "\\t";
      else if(c < 32)    out += " ";          // other control chars -> space
      else               out += StringSubstr(src, i, 1);
   }
   return(out);
}


//+------------------------------------------------------------------+
//| Small formatting helpers                                         |
//+------------------------------------------------------------------+
string BoolStr(const bool b)
{
   return(b ? "true" : "false");
}


string Num(const double v, const int digits)
{
   if(!MathIsValidNumber(v))
      return("0");
   return(DoubleToString(v, digits));
}


string PriceStr(const double price, const string sym)
{
   int d = (int)SymbolInfoInteger(sym, SYMBOL_DIGITS);
   if(d <= 0 || d > 10)
      d = g_digits;
   if(!MathIsValidNumber(price))
      return(DoubleToString(0.0, d));
   return(DoubleToString(price, d));
}


//--- decimal places needed by the symbol's volume step, at least 2
string VolumeStr(const double vol, const string sym)
{
   double step = SymbolInfoDouble(sym, SYMBOL_VOLUME_STEP);
   int    d    = 2;
   if(step > 0.0)
   {
      d = 0;
      double s = step;
      while(d < 8 && MathAbs(s - MathRound(s)) > 1e-9)
      {
         s *= 10.0;
         d++;
      }
      if(d < 2)
         d = 2;
   }
   return(Num(vol, d));
}


string Shorten(const string s, const int max_len)
{
   if(StringLen(s) <= max_len)
      return(s);
   return(StringSubstr(s, 0, max_len) + "...");
}


//+------------------------------------------------------------------+
//| Time helpers. Protocol timestamps are epoch ms UTC.              |
//| `ts` uses TimeGMT(); position open_time is server time converted  |
//| with the current (TimeGMT - TimeCurrent) offset, which is exact   |
//| except across a DST change.                                      |
//+------------------------------------------------------------------+
long EpochMsNow()
{
   datetime t = TimeGMT();
   if(t == 0)
      t = TimeLocal();
   return((long)t * 1000);
}


long ServerToEpochMs(const datetime server_time)
{
   long offset = (long)TimeGMT() - (long)TimeCurrent();
   return(((long)server_time + offset) * 1000);
}


//+------------------------------------------------------------------+
//| Wave 2: Action ID persistence                                    |
//+------------------------------------------------------------------+
string ActionVarName()
{
   return("MT5CTL_ACT_" + IntegerToString(InpMagic));
}


long LoadLastActionId()
{
   string name = ActionVarName();
   if(!GlobalVariableCheck(name))
      return(0);
   double v = GlobalVariableGet(name);
   if(!MathIsValidNumber(v) || v < 0.0)
      return(0);
   return((long)v);
}


void SaveLastActionId(const long id)
{
   string name = ActionVarName();
   GlobalVariableSet(name, (double)id);
}


//+------------------------------------------------------------------+
//| Wave 2: Lightweight JSON helpers (no external library)           |
//+------------------------------------------------------------------+
bool JsonGetDouble(const string json, const string key, double &out)
{
   string v = "";
   if(!JsonFindKeyValue(json, key, v))
      return(false);
   StringTrimLeft(v);
   StringTrimRight(v);
   if(StringLen(v) == 0)
      return(false);
   out = StringToDouble(v);
   return(MathIsValidNumber(out));
}


bool JsonGetString(const string json, const string key, string &out)
{
   return(JsonFindKeyValue(json, key, out));
}


bool JsonExtractBlock(const string json, const string key, const ushort open_ch, const ushort close_ch, string &out)
{
   out = "";
   string pat = "\"" + key + "\"";
   int pos = StringFind(json, pat);
   if(pos < 0)
      return(false);

   int len = StringLen(json);
   int p = pos + StringLen(pat);
   while(p < len && StringGetCharacter(json, p) != open_ch)
      p++;
   if(p >= len)
      return(false);

   int start = p;
   int depth = 0;
   bool in_str = false;
   bool escaped = false;
   while(p < len)
   {
      ushort c = StringGetCharacter(json, p);
      if(escaped)
      {
         escaped = false;
      }
      else if(c == '\\' && in_str)
      {
         escaped = true;
      }
      else if(c == '"')
      {
         in_str = !in_str;
      }
      else if(!in_str)
      {
         if(c == open_ch) depth++;
         else if(c == close_ch)
         {
            depth--;
            if(depth == 0)
            {
               out = StringSubstr(json, start, p - start + 1);
               return(true);
            }
         }
      }
      p++;
   }
   return(false);
}


//+------------------------------------------------------------------+
//| Wave 2: Parse and execute actions[] array                        |
//+------------------------------------------------------------------+
void ProcessActionsArray(const string arr_json)
{
   int len = StringLen(arr_json);
   int p = 0;
   while(p < len)
   {
      // find next '{'
      while(p < len && StringGetCharacter(arr_json, p) != '{')
         p++;
      if(p >= len)
         break;

      int start = p;
      int depth = 0;
      bool in_str = false;
      bool escaped = false;
      while(p < len)
      {
         ushort c = StringGetCharacter(arr_json, p);
         if(escaped)
            escaped = false;
         else if(c == '\\' && in_str)
            escaped = true;
         else if(c == '"')
            in_str = !in_str;
         else if(!in_str)
         {
            if(c == '{') depth++;
            else if(c == '}')
            {
               depth--;
               if(depth == 0)
               {
                  p++;
                  break;
               }
            }
         }
         p++;
      }

      string obj = StringSubstr(arr_json, start, p - start);
      long id = 0;
      if(!JsonGetLong(obj, "id", id) || id <= g_last_action_id)
         continue;

      string type = "";
      if(!JsonGetString(obj, "type", type))
      {
         g_last_action_id = id;
         SaveLastActionId(id);
         continue;
      }

      string sym = "";
      double vol = 0.0, price = 0.0, sl = 0.0, tp = 0.0;
      long ticket = 0;
      string comment = "";
      JsonGetString(obj, "symbol", sym);
      JsonGetDouble(obj, "volume", vol);
      JsonGetDouble(obj, "price", price);
      JsonGetDouble(obj, "sl", sl);
      JsonGetDouble(obj, "tp", tp);
      JsonGetLong(obj, "ticket", ticket);
      JsonGetString(obj, "comment", comment);

      ExecuteTradeAction(id, type, sym, vol, price, sl, tp, ticket, comment);
      g_last_action_id = id;
      SaveLastActionId(id);
   }
}


double NormalizeSymbolLot(const string sym, double lot)
{
   double min_lot  = SymbolInfoDouble(sym, SYMBOL_VOLUME_MIN);
   double max_lot  = SymbolInfoDouble(sym, SYMBOL_VOLUME_MAX);
   double step_lot = SymbolInfoDouble(sym, SYMBOL_VOLUME_STEP);
   if(step_lot <= 0.0) step_lot = 0.01;
   if(min_lot <= 0.0)  min_lot  = 0.01;
   if(max_lot <= 0.0)  max_lot  = 100.0;
   if(lot < min_lot)   lot = min_lot;
   if(lot > max_lot)   lot = max_lot;
   lot = MathFloor(lot / step_lot + 1e-9) * step_lot;
   int digits = 2;
   double s = step_lot;
   int d = 0;
   while(d < 8 && MathAbs(s - MathRound(s)) > 1e-9)
   {
      s *= 10.0;
      d++;
   }
   if(d > digits) digits = d;
   return(NormalizeDouble(lot, digits));
}


void ExecuteTradeAction(const long id, const string type_in, const string sym_in,
                        const double vol_in, const double price_in,
                        const double sl_in, const double tp_in,
                        const long ticket, const string comment)
{
   string type = type_in;
   StringToLower(type);

   string sym = sym_in;
   StringTrimLeft(sym);
   StringTrimRight(sym);
   if(StringLen(sym) == 0)
      sym = g_symbol;

   if(type == "buy" || type == "sell" || type == "buy_limit" || type == "sell_limit" ||
      type == "buy_stop" || type == "sell_stop")
   {
      if(!SymbolSelect(sym, true))
      {
         AddEvent("warn", "Action #" + IntegerToString(id) + " failed: unknown symbol " + sym);
         return;
      }
      int digits = (int)SymbolInfoInteger(sym, SYMBOL_DIGITS);
      double vol = NormalizeSymbolLot(sym, vol_in > 0.0 ? vol_in : InpLot);
      double sl  = (sl_in > 0.0) ? NormalizeDouble(sl_in, digits) : 0.0;
      double tp  = (tp_in > 0.0) ? NormalizeDouble(tp_in, digits) : 0.0;
      double pr  = (price_in > 0.0) ? NormalizeDouble(price_in, digits) : 0.0;
      string cmt = (StringLen(comment) > 0) ? comment : ("MT5Ctl #" + IntegerToString(id));

      g_trade.SetTypeFillingBySymbol(sym);
      bool ok = false;
      if(type == "buy")
         ok = g_trade.Buy(vol, sym, 0.0, sl, tp, cmt);
      else if(type == "sell")
         ok = g_trade.Sell(vol, sym, 0.0, sl, tp, cmt);
      else if(type == "buy_limit")
         ok = g_trade.BuyLimit(vol, pr, sym, sl, tp, ORDER_TIME_GTC, 0, cmt);
      else if(type == "sell_limit")
         ok = g_trade.SellLimit(vol, pr, sym, sl, tp, ORDER_TIME_GTC, 0, cmt);
      else if(type == "buy_stop")
         ok = g_trade.BuyStop(vol, pr, sym, sl, tp, ORDER_TIME_GTC, 0, cmt);
      else if(type == "sell_stop")
         ok = g_trade.SellStop(vol, pr, sym, sl, tp, ORDER_TIME_GTC, 0, cmt);

      if(ok)
         AddEvent("info", type + " " + sym + " " + VolumeStr(vol, sym) + " ok");
      else
         AddEvent("warn", type + " " + sym + " failed: " + g_trade.ResultRetcodeDescription());
      return;
   }

   if(type == "modify_pos")
   {
      if(ticket <= 0 || !PositionSelectByTicket((ulong)ticket))
      {
         AddEvent("warn", "modify_pos #" + IntegerToString(ticket) + " not found");
         return;
      }
      string psym = PositionGetString(POSITION_SYMBOL);
      int digits = (int)SymbolInfoInteger(psym, SYMBOL_DIGITS);
      double sl = (sl_in > 0.0) ? NormalizeDouble(sl_in, digits) : 0.0;
      double tp = (tp_in > 0.0) ? NormalizeDouble(tp_in, digits) : 0.0;
      if(g_trade.PositionModify((ulong)ticket, sl, tp))
         AddEvent("info", "Modified #" + IntegerToString(ticket));
      else
         AddEvent("warn", "Modify #" + IntegerToString(ticket) + " failed: " + g_trade.ResultRetcodeDescription());
      return;
   }

   if(type == "close_pos")
   {
      if(ticket <= 0 || !PositionSelectByTicket((ulong)ticket))
      {
         AddEvent("warn", "close_pos #" + IntegerToString(ticket) + " not found");
         return;
      }
      string psym = PositionGetString(POSITION_SYMBOL);
      double pos_vol = PositionGetDouble(POSITION_VOLUME);
      g_trade.SetTypeFillingBySymbol(psym);
      bool ok = false;
      if(vol_in > 0.0 && vol_in < pos_vol - 1e-6)
         ok = g_trade.PositionClosePartial((ulong)ticket, NormalizeSymbolLot(psym, vol_in));
      else
         ok = g_trade.PositionClose((ulong)ticket);
      if(ok)
         AddEvent("info", "Closed #" + IntegerToString(ticket));
      else
         AddEvent("warn", "Close #" + IntegerToString(ticket) + " failed: " + g_trade.ResultRetcodeDescription());
      return;
   }

   if(type == "breakeven")
   {
      if(ticket <= 0 || !PositionSelectByTicket((ulong)ticket))
         return;
      string psym = PositionGetString(POSITION_SYMBOL);
      int digits = (int)SymbolInfoInteger(psym, SYMBOL_DIGITS);
      double open_p = NormalizeDouble(PositionGetDouble(POSITION_PRICE_OPEN), digits);
      double cur_tp = PositionGetDouble(POSITION_TP);
      if(g_trade.PositionModify((ulong)ticket, open_p, cur_tp))
         AddEvent("info", "Break-even #" + IntegerToString(ticket));
      else
         AddEvent("warn", "Break-even #" + IntegerToString(ticket) + " failed: " + g_trade.ResultRetcodeDescription());
      return;
   }

   if(type == "reverse_pos")
   {
      if(ticket <= 0 || !PositionSelectByTicket((ulong)ticket))
         return;
      string psym = PositionGetString(POSITION_SYMBOL);
      double pos_vol = PositionGetDouble(POSITION_VOLUME);
      ENUM_POSITION_TYPE ptype = (ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE);
      g_trade.SetTypeFillingBySymbol(psym);
      if(g_trade.PositionClose((ulong)ticket))
      {
         bool ok = (ptype == POSITION_TYPE_BUY)
            ? g_trade.Sell(pos_vol, psym, 0.0, 0.0, 0.0, "Reverse #" + IntegerToString(ticket))
            : g_trade.Buy(pos_vol, psym, 0.0, 0.0, 0.0, "Reverse #" + IntegerToString(ticket));
         if(ok)
            AddEvent("info", "Reversed #" + IntegerToString(ticket));
         else
            AddEvent("warn", "Reverse open failed: " + g_trade.ResultRetcodeDescription());
      }
      else
      {
         AddEvent("warn", "Reverse close #" + IntegerToString(ticket) + " failed");
      }
      return;
   }

   if(type == "close_winners" || type == "close_losers" || type == "close_buys" || type == "close_sells")
   {
      int closed = 0;
      for(int i = PositionsTotal() - 1; i >= 0; i--)
      {
         ulong t = PositionGetTicket(i);
         if(t == 0) continue;
         if((long)PositionGetInteger(POSITION_MAGIC) != InpMagic) continue;
         double prof = PositionGetDouble(POSITION_PROFIT);
         ENUM_POSITION_TYPE ptype = (ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE);
         bool match = false;
         if(type == "close_winners" && prof > 0.0) match = true;
         else if(type == "close_losers" && prof < 0.0) match = true;
         else if(type == "close_buys" && ptype == POSITION_TYPE_BUY) match = true;
         else if(type == "close_sells" && ptype == POSITION_TYPE_SELL) match = true;
         if(match)
         {
            string psym = PositionGetString(POSITION_SYMBOL);
            g_trade.SetTypeFillingBySymbol(psym);
            if(g_trade.PositionClose(t)) closed++;
         }
      }
      AddEvent("info", type + ": closed " + IntegerToString(closed));
   }
}


//+------------------------------------------------------------------+
//| Wave 2: Risk Guards (Trailing Stop & Daily Loss Limit)           |
//+------------------------------------------------------------------+
void EnforceGuards()
{
   //--- 1) Trailing stop
   if(g_guard_trailing_pts > 0)
   {
      int step_pts = (g_guard_trailing_step > 0) ? g_guard_trailing_step : 50;
      for(int i = PositionsTotal() - 1; i >= 0; i--)
      {
         ulong ticket = PositionGetTicket(i);
         if(ticket == 0) continue;
         if((long)PositionGetInteger(POSITION_MAGIC) != InpMagic) continue;

         string psym = PositionGetString(POSITION_SYMBOL);
         double pt = SymbolInfoDouble(psym, SYMBOL_POINT);
         int digits = (int)SymbolInfoInteger(psym, SYMBOL_DIGITS);
         if(pt <= 0.0) continue;

         ENUM_POSITION_TYPE ptype = (ENUM_POSITION_TYPE)PositionGetInteger(POSITION_TYPE);
         double open_p = PositionGetDouble(POSITION_PRICE_OPEN);
         double cur_sl = PositionGetDouble(POSITION_SL);
         double cur_tp = PositionGetDouble(POSITION_TP);
         double bid = SymbolInfoDouble(psym, SYMBOL_BID);
         double ask = SymbolInfoDouble(psym, SYMBOL_ASK);

         if(ptype == POSITION_TYPE_BUY)
         {
            double prof_pts = (bid - open_p) / pt;
            if(prof_pts >= g_guard_trailing_pts)
            {
               double new_sl = NormalizeDouble(bid - g_guard_trailing_pts * pt, digits);
               if(new_sl > open_p && (cur_sl <= 0.0 || new_sl >= cur_sl + step_pts * pt))
                  g_trade.PositionModify(ticket, new_sl, cur_tp);
            }
         }
         else if(ptype == POSITION_TYPE_SELL)
         {
            double prof_pts = (open_p - ask) / pt;
            if(prof_pts >= g_guard_trailing_pts)
            {
               double new_sl = NormalizeDouble(ask + g_guard_trailing_pts * pt, digits);
               if(new_sl < open_p && (cur_sl <= 0.0 || new_sl <= cur_sl - step_pts * pt))
                  g_trade.PositionModify(ticket, new_sl, cur_tp);
            }
         }
      }
   }

   //--- 2) Daily loss limit
   if(g_guard_daily_loss_pct > 0.0 && !g_halted)
   {
      double balance = AccountInfoDouble(ACCOUNT_BALANCE);
      if(balance > 0.0)
      {
         MqlDateTime dt;
         TimeToStruct(TimeCurrent(), dt);
         dt.hour = 0; dt.min = 0; dt.sec = 0;
         datetime day_start = StructToTime(dt);

         double daily_pnl = 0.0;
         if(HistorySelect(day_start, TimeCurrent()))
         {
            int total = HistoryDealsTotal();
            for(int i = 0; i < total; i++)
            {
               ulong deal = HistoryDealGetTicket(i);
               if(deal == 0) continue;
               long entry = HistoryDealGetInteger(deal, DEAL_ENTRY);
               if(entry == DEAL_ENTRY_OUT || entry == DEAL_ENTRY_INOUT)
               {
                  daily_pnl += HistoryDealGetDouble(deal, DEAL_PROFIT)
                             + HistoryDealGetDouble(deal, DEAL_SWAP)
                             + HistoryDealGetDouble(deal, DEAL_COMMISSION);
               }
            }
         }
         for(int i = 0; i < PositionsTotal(); i++)
         {
            if(PositionGetTicket(i) != 0)
               daily_pnl += PositionGetDouble(POSITION_PROFIT);
         }

         double max_loss = -(balance * g_guard_daily_loss_pct / 100.0);
         if(daily_pnl <= max_loss)
         {
            g_halted = true;
            g_close_pending = true;
            AddEvent("warn", "Daily loss limit (" + DoubleToString(g_guard_daily_loss_pct, 1) +
                             "%) hit: PnL=" + DoubleToString(daily_pnl, 2) + " -> halted");
         }
      }
   }
}


//+------------------------------------------------------------------+
//| Wave 2: Quotes, OHLC Bars, and Closed Deal History               |
//+------------------------------------------------------------------+
string BuildQuotesJson()
{
   string candidates[16];
   int nc = 0;
   candidates[nc++] = g_symbol;
   if(StringLen(g_chart_symbol) > 0)
      candidates[nc++] = g_chart_symbol;
   candidates[nc++] = "EURUSD";
   candidates[nc++] = "GBPUSD";
   candidates[nc++] = "USDJPY";
   candidates[nc++] = "XAUUSD";
   candidates[nc++] = "USDCHF";
   candidates[nc++] = "AUDUSD";
   candidates[nc++] = "USDCAD";
   candidates[nc++] = "NZDUSD";
   candidates[nc++] = "EURJPY";
   candidates[nc++] = "GBPJPY";
   candidates[nc++] = "BTCUSD";
   candidates[nc++] = "Volatility 75 Index";

   string out = ",\"quotes\":[";
   int written = 0;
   string seen = "|";
   for(int i = 0; i < nc && written < 16; i++)
   {
      string sym = candidates[i];
      if(StringLen(sym) == 0) continue;
      if(StringFind(seen, "|" + sym + "|") >= 0) continue;
      if(!SymbolSelect(sym, true)) continue;

      double bid = SymbolInfoDouble(sym, SYMBOL_BID);
      double ask = SymbolInfoDouble(sym, SYMBOL_ASK);
      if(bid <= 0.0) continue;

      seen += sym + "|";
      int digits = (int)SymbolInfoInteger(sym, SYMBOL_DIGITS);
      double pt  = SymbolInfoDouble(sym, SYMBOL_POINT);
      long spr   = SymbolInfoInteger(sym, SYMBOL_SPREAD);

      if(written > 0) out += ",";
      out += "{";
      out += "\"symbol\":\"" + Escape(sym) + "\"";
      out += ",\"bid\":" + Num(bid, digits);
      out += ",\"ask\":" + Num(ask, digits);
      out += ",\"spread\":" + IntegerToString(spr);
      out += ",\"digits\":" + IntegerToString(digits);
      out += ",\"point\":" + Num(pt, digits > 0 ? digits + 1 : 5);
      out += "}";
      written++;
   }
   out += "]";
   return(out);
}

//+------------------------------------------------------------------+
//| Dedicated broker OHLCV history (CopyRates on _Symbol/_Period)    |
//| Independent of the chart request; fed to /api/state as           |
//| "ohlcv_history" so the bridge can serve GET /api/history.        |
//| NOTE: MQL5 cannot be compiled locally — requires on-device       |
//| compile via MetaEditor / EA re-verification.                     |
//+------------------------------------------------------------------+
string BuildOhlcvHistoryJson()
{
   int count = InpHistoryBars;
   if(count < 1)   count = 1;
   if(count > 2000) count = 2000;

   int digits = (int)SymbolInfoInteger(_Symbol, SYMBOL_DIGITS);
   if(digits <= 0 || digits > 10)
      digits = g_digits;
   if(digits <= 0 || digits > 10)
      digits = 5;

   MqlRates rates[];
   ArraySetAsSeries(rates, false);
   int copied = CopyRates(_Symbol, _Period, 0, count, rates);

   string out = ",\"ohlcv_history\":{";
   out += "\"symbol\":\"" + Escape(_Symbol) + "\"";
   out += ",\"timeframe\":\"" + TimeframeLabel(_Period) + "\"";
   out += ",\"count\":" + IntegerToString(count) + "}";
   out += ",\"ohlcv_bars\":[";
   if(copied > 0)
   {
      for(int i = 0; i < copied; i++)
      {
         if(i > 0) out += ",";
         out += "{";
         out += "\"t\":" + IntegerToString(ServerToEpochMs(rates[i].time));
         out += ",\"o\":" + Num(rates[i].open, digits);
         out += ",\"h\":" + Num(rates[i].high, digits);
         out += ",\"l\":" + Num(rates[i].low, digits);
         out += ",\"c\":" + Num(rates[i].close, digits);
         out += ",\"v\":" + IntegerToString((long)rates[i].tick_volume);
         out += "}";
      }
   }
   out += "]";
   return(out);
}



string BuildBarsJson()
{
   string sym = g_chart_symbol;
   if(StringLen(sym) == 0)
      sym = g_symbol;
   int count = g_chart_count;
   if(count < 1)   count = 1;
   if(count > 240) count = 240;

   int digits = (int)SymbolInfoInteger(sym, SYMBOL_DIGITS);
   if(digits <= 0 || digits > 10)
      digits = g_digits;
   if(digits <= 0 || digits > 10)
      digits = 5;

   MqlRates rates[];
   ArraySetAsSeries(rates, false);
   int copied = CopyRates(sym, g_chart_tf, 0, count, rates);

   string out = ",\"chart\":{\"symbol\":\"" + Escape(sym) +
                "\",\"timeframe\":\"" + TimeframeLabel(g_chart_tf) +
                "\",\"count\":" + IntegerToString(count) + "}";
   out += ",\"bars\":[";
   if(copied > 0)
   {
      for(int i = 0; i < copied; i++)
      {
         if(i > 0) out += ",";
         out += "{";
         out += "\"t\":" + IntegerToString(ServerToEpochMs(rates[i].time));
         out += ",\"o\":" + Num(rates[i].open, digits);
         out += ",\"h\":" + Num(rates[i].high, digits);
         out += ",\"l\":" + Num(rates[i].low, digits);
         out += ",\"c\":" + Num(rates[i].close, digits);
         out += ",\"v\":" + IntegerToString((long)rates[i].tick_volume);
         out += "}";
      }
   }
   out += "]";
   return(out);
}


string BuildHistoryJson()
{
   string out = ",\"history\":[";
   datetime to_t = TimeCurrent();
   datetime from_t = to_t - 30 * 86400;
   if(from_t < 0) from_t = 0;

   if(HistorySelect(from_t, to_t))
   {
      int total = HistoryDealsTotal();
      int written = 0;
      for(int i = total - 1; i >= 0 && written < 25; i--)
      {
         ulong deal = HistoryDealGetTicket(i);
         if(deal == 0) continue;
         long entry = HistoryDealGetInteger(deal, DEAL_ENTRY);
         if(entry != DEAL_ENTRY_OUT && entry != DEAL_ENTRY_INOUT)
            continue;

         string dsym = HistoryDealGetString(deal, DEAL_SYMBOL);
         long dtype  = HistoryDealGetInteger(deal, DEAL_TYPE);
         string tstr = (dtype == DEAL_TYPE_BUY) ? "buy" : "sell";
         double vol  = HistoryDealGetDouble(deal, DEAL_VOLUME);
         double pr   = HistoryDealGetDouble(deal, DEAL_PRICE);
         double prof = HistoryDealGetDouble(deal, DEAL_PROFIT);
         double swap = HistoryDealGetDouble(deal, DEAL_SWAP);
         double comm = HistoryDealGetDouble(deal, DEAL_COMMISSION);
         datetime dt = (datetime)HistoryDealGetInteger(deal, DEAL_TIME);

         if(written > 0) out += ",";
         out += "{";
         out += "\"ticket\":" + IntegerToString((long)deal);
         out += ",\"symbol\":\"" + Escape(dsym) + "\"";
         out += ",\"type\":\"" + tstr + "\"";
         out += ",\"volume\":" + VolumeStr(vol, dsym);
         out += ",\"price\":" + PriceStr(pr, dsym);
         out += ",\"profit\":" + Num(prof, 2);
         out += ",\"swap\":" + Num(swap, 2);
         out += ",\"commission\":" + Num(comm, 2);
         out += ",\"ts\":" + IntegerToString(ServerToEpochMs(dt));
         out += "}";
         written++;
      }
   }
   out += "]";
   return(out);
}
//+------------------------------------------------------------------+
