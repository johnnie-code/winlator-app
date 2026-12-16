//+------------------------------------------------------------------+
//|                                                  MT5Control.mq5  |
//|              MT5 Lab - control bridge, Expert Advisor side (v1)  |
//|                                                                  |
//|  Reports account / position state to a local HTTP bridge and     |
//|  applies control commands: pause entries, kill switch, close all.|
//|                                                                  |
//|  IMPORTANT - WebRequest permission:                              |
//|  Tools -> Options -> Expert Advisors ->                          |
//|  "Allow WebRequest for listed URL" and add the bridge base URL,  |
//|  e.g.  http://127.0.0.1:8765                                     |
//|  Without this, every WebRequest() call fails with error 4014     |
//|  and the EA will only trade locally (no reporting, no commands). |
//|                                                                  |
//|  See ../PROTOCOL.md for the wire contract and ./README.md for    |
//|  install steps, inputs and control semantics.                    |
//+------------------------------------------------------------------+
#property copyright   "MT5 Lab"
#property version     "1.0.0"
#property description "MT5Control - reports state to a local HTTP bridge and applies pause / kill switch / close-all commands."

#include <Trade\Trade.mqh>

//--- protocol / build constants -------------------------------------
#define EA_NAME          "MT5Control"
#define EA_VERSION       "1.0.0"
#define SCHEMA_VERSION   1
#define WEB_TIMEOUT_MS   500     // WebRequest timeout, must stay short
#define MAX_EVENTS       20      // protocol: max events per state batch
#define DEVIATION_POINTS 20      // slippage tolerance for market orders
#define NET_PRINT_MS     10000   // min gap between network prints (ms)
#define NET_EVENT_MS     60000   // min gap between network warn events (ms)

//--- inputs ---------------------------------------------------------
input string          InpSymbol           = "";            // Symbol (empty = chart symbol)
input ENUM_TIMEFRAMES InpTimeframe        = PERIOD_M15;    // Signal timeframe
input double          InpLot              = 0.01;          // Fixed lot size
input bool            InpUseRiskPercent   = false;         // Size positions by risk percent
input double          InpRiskPercent      = 0.5;           // Risk per trade (% of balance)
input int             InpStopLossPoints   = 300;           // Stop loss (points, 0 = none)
input int             InpTakeProfitPoints = 600;           // Take profit (points, 0 = none)
input int             InpMaxSpreadPoints  = 30;            // Max spread for entries (points, 0 = no limit)
input long            InpMagic            = 20261216;      // Magic number (tags this EA's positions)
input string          InpControlUrl       = "http://127.0.0.1:8765"; // Bridge base URL
input int             InpPushSeconds      = 1;             // Push/poll interval (seconds)
input bool            InpEnableTrading    = true;          // false = report and poll only

//--- globals --------------------------------------------------------
CTrade   g_trade;

string   g_base_url      = "";             // InpControlUrl without trailing '/'
string   g_symbol        = "";             // resolved trading symbol
int      g_digits        = 5;              // symbol digits
double   g_point         = 0.0;            // symbol point size
bool     g_symbol_ok     = false;          // symbol validated in OnInit

int      g_h_ema_fast    = INVALID_HANDLE; // EMA(9) handle
int      g_h_ema_slow    = INVALID_HANDLE; // EMA(21) handle
datetime g_last_bar      = 0;              // last processed bar open time
long     g_ticks         = 0;              // OnTick counter (stats.ticks)

//--- applied control state (mirrors PROTOCOL.md) --------------------
bool     g_paused         = false;         // entries blocked, positions kept
bool     g_halted         = false;         // kill switch active
long     g_applied_seq    = 0;             // last executed close_all_seq
bool     g_close_pending  = false;         // a close-all still has positions to close

//--- last signal ----------------------------------------------------
bool     g_sig_valid  = false;
long     g_sig_ts     = 0;
string   g_sig_action = "";
string   g_sig_reason = "";
double   g_sig_price  = 0.0;

//--- pending event queue (parallel arrays: no struct copies needed) --
long     g_ev_ts[];
string   g_ev_level[];
string   g_ev_msg[];

//--- throttling for network diagnostics -----------------------------
ulong    g_last_net_print_ms = 0;
ulong    g_last_net_event_ms = 0;
bool     g_spread_note_done  = false;      // one spread note per bar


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
      Print("MT5Control: InpControlUrl is empty. Set it to the bridge base URL, e.g. http://127.0.0.1:8765");
      return(INIT_PARAMETERS_INCORRECT);
   }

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

   //--- indicator handles
   g_h_ema_fast = iMA(g_symbol, InpTimeframe, 9, 0, MODE_EMA, PRICE_CLOSE);
   g_h_ema_slow = iMA(g_symbol, InpTimeframe, 21, 0, MODE_EMA, PRICE_CLOSE);
   if(g_h_ema_fast == INVALID_HANDLE || g_h_ema_slow == INVALID_HANDLE)
   {
      Print("MT5Control: failed to create EMA handles (error ", GetLastError(), "). EA stopped.");
      if(g_h_ema_fast != INVALID_HANDLE)
         IndicatorRelease(g_h_ema_fast);
      if(g_h_ema_slow != INVALID_HANDLE)
         IndicatorRelease(g_h_ema_slow);
      g_h_ema_fast = INVALID_HANDLE;
      g_h_ema_slow = INVALID_HANDLE;
      return(INIT_FAILED);
   }

   //--- restore the last applied close-all sequence from the terminal's
   //--- global variables so a restart does not re-run an old close-all
   g_applied_seq = LoadAppliedSeq();

   //--- seed the bar tracker: never trade on the bar we were attached to
   g_last_bar = iTime(g_symbol, InpTimeframe, 0);

   //--- timer drives push/poll (network); OnTick drives trading
   int secs = (int)MathMax(1.0, (double)InpPushSeconds);
   if(!EventSetTimer(secs))
   {
      Print("MT5Control: EventSetTimer(", secs, ") failed (error ", GetLastError(), "). EA stopped.");
      if(g_h_ema_fast != INVALID_HANDLE)
         IndicatorRelease(g_h_ema_fast);
      if(g_h_ema_slow != INVALID_HANDLE)
         IndicatorRelease(g_h_ema_slow);
      g_h_ema_fast = INVALID_HANDLE;
      g_h_ema_slow = INVALID_HANDLE;
      return(INIT_FAILED);
   }
   g_symbol_ok = true;

   //--- start-up event + journal summary
   AddEvent("info", "EA started: " + g_symbol + " " + EnumToString(InpTimeframe) +
                    " v" + EA_VERSION + " server=" + AccountInfoString(ACCOUNT_SERVER));

   Print("MT5Control v", EA_VERSION, " started | symbol=", g_symbol,
         " tf=", EnumToString(InpTimeframe), " magic=", InpMagic,
         " push=", secs, "s url=", g_base_url);
   Print("MT5Control: account ", AccountInfoInteger(ACCOUNT_LOGIN),
         " on ", AccountInfoString(ACCOUNT_SERVER),
         " currency=", AccountInfoString(ACCOUNT_CURRENCY));
   if(!InpEnableTrading)
      Print("MT5Control: InpEnableTrading=false -> new entries disabled; kill-switch/close-all commands still close positions.");
   Print("MT5Control: make sure '", g_base_url,
         "' is listed under Tools > Options > Expert Advisors > Allow WebRequest for listed URL.");

   return(INIT_SUCCEEDED);
}


//+------------------------------------------------------------------+
//| Expert deinitialization                                          |
//+------------------------------------------------------------------+
void OnDeinit(const int reason)
{
   EventKillTimer();

   if(g_h_ema_fast != INVALID_HANDLE)
      IndicatorRelease(g_h_ema_fast);
   if(g_h_ema_slow != INVALID_HANDLE)
      IndicatorRelease(g_h_ema_slow);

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
//| Starter strategy: EMA(9) / EMA(21) cross on closed bars.         |
//| Buy when EMA9 crosses above EMA21, sell when it crosses below.   |
//| Flat only - no pyramiding, no hedging, no reversal logic.        |
//+------------------------------------------------------------------+
void EvaluateSignal()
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
   if(!cross_up && !cross_down)
      return;

   string action = cross_up ? "buy" : "sell";
   string reason = cross_up ? "EMA9 crossed above EMA21" : "EMA9 crossed below EMA21";

   double ref_price = cross_up ? SymbolInfoDouble(g_symbol, SYMBOL_ASK)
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

   OpenTrade(cross_up ? ORDER_TYPE_BUY : ORDER_TYPE_SELL);
}


//+------------------------------------------------------------------+
//| Spread filter for entries                                        |
//+------------------------------------------------------------------+
bool SpreadOk()
{
   if(InpMaxSpreadPoints <= 0)
      return(true);   // limit disabled

   long spread = SymbolInfoInteger(g_symbol, SYMBOL_SPREAD);
   if(spread <= InpMaxSpreadPoints)
      return(true);

   if(!g_spread_note_done)
   {
      g_spread_note_done = true;
      AddEvent("info", "entry skipped: spread " + IntegerToString(spread) +
                       " pts > " + IntegerToString(InpMaxSpreadPoints));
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
