package com.antigem.mt5control

import org.json.JSONArray
import org.json.JSONObject

/**
 * Documentation builders for the CrimsonDesk Agent API (port 8766).
 *
 * All response keys use snake_case. Request bodies accept the documented
 * camelCase spellings as well as their snake_case equivalents.
 */
object AgentApiDocs {
    const val API_VERSION = "1.0.0"
    const val SERVICE_NAME = "crimsondesk-agent-api"

    // ---------------------------------------------------------------------
    // OpenAPI 3.1.0
    // ---------------------------------------------------------------------

    fun openApiJson(): String = buildOpenApi().toString()

    private fun buildOpenApi(): JSONObject {
        val doc = JSONObject()
        doc.put("openapi", "3.1.0")

        val info = JSONObject()
        info.put("title", "CrimsonDesk Agent API")
        info.put("version", API_VERSION)
        info.put(
            "description",
            "Token-protected HTTP API for inspecting CrimsonDesk, uploading and compiling MQL5 experts, " +
                "running Strategy Tester backtests, configuring and starting/stopping bots, switching broker " +
                "accounts, reading live EA state, and polling events/notifications. " +
                "Public base (Render relay): https://crimsondesk-relay.onrender.com/v1. " +
                "On-device fallback: http://127.0.0.1:8766. " +
                "The MT5 EA bridge is public at https://crimsondesk-relay.onrender.com/mt5 and requires " +
                "'X-API-Key: <BRIDGE_TOKEN>'. When the phone app or its relay tunnel is down, relay routes return " +
                "HTTP 503 {\"ok\":false,\"error\":\"phone_offline\"}. " +
                "All JSON keys are snake_case. Authenticate with 'Authorization: Bearer <token>' or " +
                "'X-API-Key: <token>'; only GET /v1/health is public. Rate limit: 600 requests per 60 seconds.",
        )
        doc.put("info", info)

        val publicBase = RelayConfig.DEFAULT_RELAY_URL
        val servers = JSONArray()
        servers.put(
            JSONObject()
                .put("url", publicBase)
                .put(
                    "description",
                    "Public relay (Render). Agent API public base: $publicBase/v1. " +
                        "Returns 503 phone_offline when the app or tunnel is down.",
                ),
        )
        servers.put(
            JSONObject()
                .put("url", "http://127.0.0.1:${AgentApiServer.DEFAULT_PORT}")
                .put("description", "On-device loopback fallback (default local)"),
        )
        servers.put(
            JSONObject()
                .put("url", "http://<lan-ip>:${AgentApiServer.DEFAULT_PORT}")
                .put("description", "LAN address when LAN access is enabled"),
        )
        doc.put("servers", servers)

        val tags = JSONArray()
        for ((name, desc) in listOf(
            "system" to "Health, OpenAPI and agent guide",
            "status" to "Live status, EA state and control flags",
            "accounts" to "Broker account profiles and switching",
            "bots" to "Bot instances and runtime control",
            "experts" to "MQL5 expert source, compile and backtest jobs",
            "jobs" to "Compile, backtest and attach jobs",
            "control" to "Trading control flags (pause, kill switch, close all)",
            "notifications" to "In-app notification log and category preferences",
        )) {
            tags.put(JSONObject().put("name", name).put("description", desc))
        }
        doc.put("tags", tags)

        val globalSecurity = JSONArray()
        globalSecurity.put(JSONObject().put("bearerAuth", JSONArray()))
        globalSecurity.put(JSONObject().put("apiKeyAuth", JSONArray()))
        doc.put("security", globalSecurity)

        doc.put("paths", buildPaths())
        doc.put("components", buildComponents())
        return doc
    }

    private fun buildComponents(): JSONObject {
        val schemes = JSONObject()
        schemes.put(
            "bearerAuth",
            JSONObject()
                .put("type", "http")
                .put("scheme", "bearer")
                .put("description", "Authorization: Bearer <token>"),
        )
        schemes.put(
            "apiKeyAuth",
            JSONObject()
                .put("type", "apiKey")
                .put("in", "header")
                .put("name", "X-API-Key")
                .put("description", "Token in the X-API-Key header"),
        )

        val s = JSONObject()
        s.put("Error", objectSchema(listOf("ok", "error"), "ok" to boolConst(false), "error" to stringType()))
        s.put("OkResponse", objectSchema(listOf("ok"), "ok" to boolConst(true)))

        s.put(
            "HealthResponse",
            objectSchema(
                listOf("ok", "service", "version"),
                "ok" to boolConst(true),
                "service" to stringType(),
                "version" to stringType(),
            ),
        )

        s.put(
            "Flags",
            objectSchema(
                listOf("pause_entries", "kill_switch", "close_all_seq"),
                "pause_entries" to booleanType(),
                "kill_switch" to booleanType(),
                "close_all_seq" to integerType(),
            ),
        )

        s.put(
            "Guards",
            objectSchema(
                listOf("daily_loss_pct", "max_spread_pts", "trailing_pts", "trailing_step_pts"),
                "daily_loss_pct" to numberType(),
                "max_spread_pts" to integerType(),
                "trailing_pts" to integerType(),
                "trailing_step_pts" to integerType(),
            ),
        )

        s.put(
            "PriceAlert",
            objectSchema(
                listOf("symbol", "target_price", "above"),
                "symbol" to stringType(),
                "target_price" to numberType(),
                "above" to booleanType(),
            ),
        )

        s.put(
            "ActiveAccount",
            objectSchema(listOf("login", "server"), "login" to stringType(), "server" to stringType()),
        )

        s.put(
            "AccountProfile",
            objectSchema(
                listOf("id", "name", "login", "server", "active"),
                "id" to stringType(),
                "name" to stringType(),
                "login" to stringType(),
                "server" to stringType(),
                "active" to booleanType(),
            ),
        )

        s.put(
            "AccountsResponse",
            objectSchema(
                listOf("ok", "active", "accounts"),
                "ok" to boolTrue(),
                "active" to ref("ActiveAccount"),
                "accounts" to arrayOf(ref("AccountProfile")),
            ),
        )

        s.put(
            "AccountCreateRequest",
            objectSchema(
                listOf("login", "server"),
                "name" to stringType("Optional profile label"),
                "login" to stringType("Broker account login"),
                "password" to stringType("Broker password (write-only, never returned)"),
                "server" to stringType("Broker server name"),
            ),
        )

        s.put(
            "AccountSwitchRequest",
            objectSchema(
                emptyList(),
                "id" to stringType("Profile id (login_server, lowercase)"),
                "login" to stringType("Account login (use with server)"),
                "server" to stringType("Broker server (use with login)"),
            ),
        )

        s.put(
            "AccountSwitchResponse",
            objectSchema(
                listOf("ok", "active", "message"),
                "ok" to boolTrue(),
                "active" to ref("ActiveAccount"),
                "message" to stringType(),
            ),
        )

        s.put(
            "AccountDeleteResponse",
            objectSchema(
                listOf("ok", "deleted", "accounts"),
                "ok" to boolTrue(),
                "deleted" to stringType("Deleted profile id"),
                "accounts" to arrayOf(ref("AccountProfile")),
            ),
        )

        s.put(
            "BotRisk",
            objectSchema(listOf("label"), "label" to stringType()),
        )

        s.put(
            "BotParamOption",
            objectSchema(listOf("value", "label"), "value" to stringType(), "label" to stringType()),
        )

        s.put(
            "BotParamSpec",
            objectSchema(
                listOf("key", "label", "kind", "options"),
                "key" to stringType(),
                "label" to stringType(),
                "kind" to enumOf("NUMBER", "INTEGER", "BOOLEAN", "CHOICE", "TEXT"),
                "default_value" to JSONObject(),
                "options" to arrayOf(ref("BotParamOption")),
                "min" to JSONObject(),
                "max" to JSONObject(),
                "step" to JSONObject(),
                "suffix" to nullable(stringType()),
                "help" to stringType(),
            ),
        )

        s.put(
            "BotTemplate",
            objectSchema(
                listOf("id", "name", "expert_name", "default_symbol", "default_period", "default_params", "params"),
                "id" to stringType(),
                "name" to stringType(),
                "tagline" to stringType(),
                "description" to stringType(),
                "risk" to ref("BotRisk"),
                "badge" to stringType(),
                "strategy_label" to stringType(),
                "expert_name" to stringType(),
                "default_symbol" to stringType(),
                "default_period" to stringType(),
                "default_params" to stringMap(),
                "params" to arrayOf(ref("BotParamSpec")),
                "tags" to JSONObject().put("type", "array").put("items", stringType()),
                "accent" to JSONObject(),
            ),
        )

        s.put(
            "BotInstance",
            objectSchema(
                listOf("id", "template_id", "name", "expert_name", "symbol", "period", "params"),
                "id" to stringType(),
                "template_id" to stringType("Template id, or 'custom' for uploaded experts"),
                "name" to stringType(),
                "expert_name" to stringType(),
                "symbol" to stringType(),
                "period" to stringType(),
                "params" to stringMap(),
                "account_id" to stringType(),
                "updated_at" to integerType(),
            ),
        )

        s.put(
            "BotRun",
            objectSchema(
                listOf("phase"),
                "bot_id" to nullable(stringType()),
                "phase" to enumOf("STOPPED", "STARTING", "ATTACHING", "RUNNING", "PAUSED", "ERROR"),
                "job_id" to nullable(stringType()),
                "message" to stringType(),
                "started_at" to integerType(),
                "updated_at" to integerType(),
            ),
        )

        s.put(
            "BotResponse",
            objectSchema(listOf("ok", "bot"), "ok" to boolTrue(), "bot" to ref("BotInstance")),
        )

        s.put(
            "BotsResponse",
            objectSchema(
                listOf("ok", "templates", "saved", "active_bot_id", "run"),
                "ok" to boolTrue(),
                "templates" to arrayOf(ref("BotTemplate")),
                "saved" to arrayOf(ref("BotInstance")),
                "active_bot_id" to nullable(stringType()),
                "run" to ref("BotRun"),
            ),
        )

        s.put(
            "BotCreateRequest",
            objectSchema(
                emptyList(),
                "id" to stringType("Optional id, ^[A-Za-z0-9_-]{1,64}\$. Defaults to templateId or custom_<expertName>"),
                "templateId" to stringType("Template id or 'custom' (default custom)"),
                "name" to stringType(),
                "expertName" to stringType("MQL5 expert name (defaults to template expert or templateId)"),
                "symbol" to stringType("Default EURUSD (or template default)"),
                "period" to stringType("Default M15 (or template default)"),
                "params" to stringMap("Input name -> value (numbers/booleans are coerced to strings)"),
                "accountId" to stringType("Optional account profile binding"),
            ),
        )

        s.put(
            "BotUpdateRequest",
            objectSchema(
                emptyList(),
                "name" to stringType(),
                "expertName" to stringType(),
                "symbol" to stringType(),
                "period" to stringType(),
                "params" to stringMap("Merged over existing params"),
                "accountId" to stringType(),
            ),
        )

        s.put(
            "BotStartRequest",
            objectSchema(
                emptyList(),
                "symbol" to stringType(),
                "period" to stringType(),
                "params" to stringMap("Merged over the bot's params"),
                "accountId" to stringType(),
            ),
        )

        s.put(
            "RunResponse",
            objectSchema(listOf("ok", "run"), "ok" to boolTrue(), "run" to ref("BotRun")),
        )

        s.put(
            "StartBotResponse",
            objectSchema(
                listOf("ok", "run", "bot"),
                "ok" to boolTrue(),
                "run" to ref("BotRun"),
                "bot" to ref("BotInstance"),
            ),
        )

        s.put(
            "DeleteResponse",
            objectSchema(listOf("ok", "deleted"), "ok" to boolTrue(), "deleted" to stringType()),
        )

        s.put(
            "ExpertEntry",
            objectSchema(
                listOf("name", "file_name", "is_built_in", "size_bytes"),
                "name" to stringType(),
                "file_name" to stringType(),
                "is_built_in" to booleanType(),
                "size_bytes" to integerType(),
            ),
        )

        s.put(
            "ExpertsResponse",
            objectSchema(listOf("ok", "experts"), "ok" to boolTrue(), "experts" to arrayOf(ref("ExpertEntry"))),
        )

        s.put(
            "ExpertSourceResponse",
            objectSchema(listOf("ok", "name", "source"), "ok" to boolTrue(), "name" to stringType(), "source" to stringType()),
        )

        s.put(
            "ExpertUploadRequest",
            objectSchema(
                listOf("source"),
                "name" to stringType("Required for POST /v1/experts; ignored on PUT /v1/experts/{name}"),
                "source" to stringType("MQL5 source, non-blank, max 512 KB"),
            ),
        )

        s.put(
            "ExpertUploadResponse",
            objectSchema(
                listOf("ok", "expert"),
                "ok" to boolTrue(),
                "expert" to objectSchema(
                    listOf("name", "is_built_in"),
                    "name" to stringType(),
                    "is_built_in" to booleanType(),
                    "file_name" to stringType(),
                ),
            ),
        )

        s.put(
            "JobSummary",
            objectSchema(
                listOf("id", "type", "expert", "state"),
                "id" to stringType(),
                "type" to enumOf("compile", "backtest", "attach"),
                "expert" to stringType(),
                "symbol" to stringType(),
                "period" to stringType(),
                "state" to enumOf("queued", "running", "done", "error"),
                "stage" to stringType(),
                "message" to stringType(),
                "updated_at" to integerType(),
            ),
        )

        s.put(
            "BacktestDeal",
            objectSchema(
                listOf("index", "time", "symbol", "type", "volume", "price", "profit", "balance"),
                "index" to integerType(),
                "time" to stringType(),
                "symbol" to stringType(),
                "type" to stringType(),
                "volume" to stringType(),
                "price" to stringType(),
                "profit" to numberType(),
                "balance" to numberType(),
            ),
        )

        s.put(
            "BacktestReport",
            objectSchema(
                listOf("net_profit", "profit_factor", "max_drawdown_pct", "total_trades"),
                "net_profit" to numberType(),
                "profit_factor" to numberType(),
                "max_drawdown_pct" to numberType(),
                "total_trades" to integerType(),
                "win_rate_pct" to numberType(),
                "sharpe_ratio" to numberType(),
                "recovery_factor" to numberType(),
                "initial_deposit" to numberType(),
                "deals" to arrayOf(ref("BacktestDeal")),
                "equity_curve" to JSONObject().put("type", "array").put("items", numberType()),
            ),
        )

        s.put(
            "Job",
            objectSchema(
                listOf("id", "type", "expert", "state"),
                "id" to stringType(),
                "type" to enumOf("compile", "backtest", "attach"),
                "expert" to stringType(),
                "symbol" to stringType(),
                "period" to stringType(),
                "visual" to booleanType(),
                "state" to enumOf("queued", "running", "done", "error"),
                "stage" to stringType(),
                "message" to stringType(),
                "updated_at" to integerType(),
                "compile_log_lines" to JSONObject().put("type", "array").put("items", stringType()),
                "compile_errors" to JSONObject().put("type", "array").put("items", stringType()),
                "compile_warnings" to JSONObject().put("type", "array").put("items", stringType()),
                "ex5_path" to stringType(),
                "report" to nullable(ref("BacktestReport")),
            ),
        )

        s.put(
            "JobResponse",
            objectSchema(listOf("ok", "job"), "ok" to boolTrue(), "job" to ref("Job")),
        )

        s.put(
            "JobsResponse",
            objectSchema(listOf("ok", "jobs"), "ok" to boolTrue(), "jobs" to arrayOf(ref("JobSummary"))),
        )

        s.put(
            "BacktestRequest",
            objectSchema(
                emptyList(),
                "symbol" to stringType("Default EURUSD"),
                "period" to stringType("Default H1"),
                "model" to integerType("0..4 (default 0)"),
                "from" to stringType("YYYY.MM.DD (default 2025.01.01)"),
                "to" to stringType("YYYY.MM.DD (default 2025.06.01)"),
                "deposit" to stringType("Default 10000"),
                "currency" to stringType("Default USD"),
                "leverage" to stringType("Default 100"),
                "visual" to booleanType("Default false"),
                "inputs" to stringMap("EA input overrides"),
            ),
        )

        s.put(
            "BacktestRequestWithExpert",
            objectSchema(
                listOf("expert"),
                "expert" to stringType("Expert name, ^[A-Za-z0-9_-]{1,40}\$"),
                "symbol" to stringType("Default EURUSD"),
                "period" to stringType("Default H1"),
                "model" to integerType("0..4 (default 0)"),
                "from" to stringType("YYYY.MM.DD (default 2025.01.01)"),
                "to" to stringType("YYYY.MM.DD (default 2025.06.01)"),
                "deposit" to stringType("Default 10000"),
                "currency" to stringType("Default USD"),
                "leverage" to stringType("Default 100"),
                "visual" to booleanType("Default false"),
                "inputs" to stringMap("EA input overrides"),
            ),
        )

        s.put(
            "ControlPauseRequest",
            objectSchema(listOf("paused"), "paused" to booleanType()),
        )

        s.put(
            "ControlKillRequest",
            objectSchema(listOf("enabled"), "enabled" to booleanType()),
        )

        s.put(
            "FlagsResponse",
            objectSchema(listOf("ok", "flags"), "ok" to boolTrue(), "flags" to ref("Flags")),
        )

        s.put(
            "NotifEntry",
            objectSchema(
                listOf("id", "ts", "category", "title", "body", "read"),
                "id" to integerType(),
                "ts" to integerType(),
                "category" to enumOf("trade", "risk", "bot", "system"),
                "title" to stringType(),
                "body" to stringType(),
                "read" to booleanType(),
            ),
        )

        s.put(
            "NotifPrefs",
            objectSchema(
                listOf("trades", "risk", "bot", "system"),
                "trades" to booleanType(),
                "risk" to booleanType(),
                "bot" to booleanType(),
                "system" to booleanType(),
            ),
        )

        s.put(
            "NotifPrefsUpdate",
            objectSchema(
                emptyList(),
                "trades" to booleanType(),
                "risk" to booleanType(),
                "bot" to booleanType(),
                "system" to booleanType(),
            ),
        )

        s.put(
            "EventsResponse",
            objectSchema(
                listOf("ok", "entries", "prefs"),
                "ok" to boolTrue(),
                "entries" to arrayOf(ref("NotifEntry")),
                "prefs" to ref("NotifPrefs"),
            ),
        )

        s.put(
            "NotifPrefsResponse",
            objectSchema(listOf("ok", "prefs"), "ok" to boolTrue(), "prefs" to ref("NotifPrefs")),
        )

        s.put(
            "ChartResponse",
            objectSchema(
                listOf("ok", "symbol", "timeframe", "bars"),
                "ok" to boolTrue(),
                "symbol" to stringType("Broker symbol echoed by the EA chart meta"),
                "timeframe" to enumOf(*CHART_TIMEFRAMES.toTypedArray()),
                "bars" to JSONObject()
                    .put("type", "array")
                    .put(
                        "items",
                        objectSchema(
                            listOf("t", "o", "h", "l", "c", "v"),
                            "t" to integerType("Bar open time, epoch ms UTC"),
                            "o" to numberType(),
                            "h" to numberType(),
                            "l" to numberType(),
                            "c" to numberType(),
                            "v" to integerType("Tick volume"),
                        ),
                    ),
            ),
        )

        val kronosBar = objectSchema(
            listOf("t", "o", "h", "l", "c", "v"),
            "t" to integerType("Bar open time, epoch ms UTC"),
            "o" to numberType(),
            "h" to numberType(),
            "l" to numberType(),
            "c" to numberType(),
            "v" to numberType(),
        )
        val kronosBand = objectSchema(
            listOf("t", "lo", "hi"),
            "t" to integerType("Bar open time, epoch ms UTC"),
            "lo" to numberType().put("description", "p10 close"),
            "hi" to numberType().put("description", "p90 close"),
        )
        s.put(
            "KronosForecastResponse",
            objectSchema(
                listOf(
                    "ok", "symbol", "timeframe", "pred_len", "forecast", "band",
                    "bias", "expected_change_pct", "confidence", "model", "generated_at",
                ),
                "ok" to boolTrue(),
                "symbol" to stringType(),
                "timeframe" to enumOf(*CHART_TIMEFRAMES.toTypedArray()),
                "pred_len" to integerType(),
                "forecast" to JSONObject().put("type", "array").put("items", kronosBar),
                "band" to JSONObject().put("type", "array").put("items", kronosBand),
                "bias" to enumOf("bullish", "bearish", "neutral"),
                "expected_change_pct" to numberType(),
                "confidence" to numberType(),
                "model" to stringType(),
                "generated_at" to integerType(),
            ),
        )
        s.put(
            "KronosAccuracyStat",
            objectSchema(
                listOf("symbol", "timeframe", "evaluated", "direction_hit_rate", "mae_pct", "updated_at"),
                "symbol" to stringType(),
                "timeframe" to enumOf(*CHART_TIMEFRAMES.toTypedArray()),
                "evaluated" to integerType(),
                "direction_hit_rate" to numberType(),
                "mae_pct" to numberType(),
                "updated_at" to integerType(),
            ),
        )
        s.put(
            "KronosAccuracyResponse",
            objectSchema(
                listOf("ok", "stats"),
                "ok" to boolTrue(),
                "stats" to JSONObject().put("type", "array").put("items", ref("KronosAccuracyStat")),
            ),
        )

        s.put("StatusResponse", buildStatusSchema())
        s.put("StateResponse", buildStateSchema())

        val components = JSONObject()
        components.put("securitySchemes", schemes)
        components.put("schemas", s)
        return components
    }

    private fun buildStatusSchema(): JSONObject {
        val runtime = objectSchema(
            listOf("ready", "running"),
            "ready" to booleanType(),
            "running" to booleanType(),
            "container_id" to nullable(integerType()),
        )
        val eaSnapshot = objectSchema(
            listOf("ea", "account", "positions", "stats"),
            "ea" to JSONObject().put("type", "object").put("description", "EA identity (name, version, symbol, timeframe, magic, paused, halted)"),
            "account" to JSONObject().put("type", "object").put("description", "Account (login, server, currency, balance, equity, margin, free_margin, leverage)"),
            "positions" to integerType("Number of open positions"),
            "stats" to objectSchema(emptyList(), "ticks" to integerType(), "trades_today" to integerType()),
        )
        val ea = objectSchema(
            listOf("online", "last_state_at", "snapshot"),
            "online" to booleanType(),
            "last_state_at" to integerType(),
            "snapshot" to nullable(eaSnapshot),
        )
        val vps = objectSchema(
            emptyList(),
            "enabled" to booleanType(),
            "auto_restore" to booleanType(),
            "service_running" to booleanType(),
            "wake_lock_held" to booleanType(),
            "battery_exempt" to booleanType(),
            "started_at" to integerType(),
            "uptime_ms" to integerType(),
            "restarts" to integerType(),
            "last_heartbeat_at" to integerType(),
            "ea_online" to booleanType(),
            "runtime_running" to booleanType(),
            "runtime_expected" to booleanType(),
            "last_warning" to nullable(stringType()),
        )
        val api = objectSchema(
            listOf("port", "lan_enabled", "requests_served", "last_request_at"),
            "port" to integerType(),
            "lan_enabled" to booleanType(),
            "requests_served" to integerType(),
            "last_request_at" to integerType(),
        )
        return objectSchema(
            listOf("ok", "runtime", "ea", "active_bot_id", "run", "active_account", "bot_count", "vps", "api"),
            "ok" to boolTrue(),
            "runtime" to runtime,
            "ea" to ea,
            "active_bot_id" to nullable(stringType()),
            "run" to ref("BotRun"),
            "active_account" to ref("ActiveAccount"),
            "bot_count" to integerType(),
            "vps" to vps,
            "api" to api,
        )
    }

    private fun buildStateSchema(): JSONObject {
        val snapshotFull = objectSchema(
            listOf("ts", "ea", "account", "positions", "stats"),
            "ts" to integerType(),
            "ea" to JSONObject().put("type", "object"),
            "account" to JSONObject().put("type", "object"),
            "positions" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "object")),
            "stats" to JSONObject().put("type", "object"),
            "quotes" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "object")).put("description", "Only with full=1"),
            "bars" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "object")).put("description", "Only with full=1 (items: t,o,h,l,c,v)"),
            "history" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "object")).put("description", "Only with full=1"),
            "chart" to JSONObject().put("type", "object").put("description", "EA chart meta echoed with bars (symbol, timeframe, count)"),
        )
        return objectSchema(
            listOf("ok", "online", "last_state_at", "flags", "guards", "price_alerts", "last_signal", "snapshot", "events"),
            "ok" to boolTrue(),
            "online" to booleanType(),
            "last_state_at" to integerType(),
            "now" to integerType(),
            "flags" to ref("Flags"),
            "guards" to ref("Guards"),
            "price_alerts" to arrayOf(ref("PriceAlert")),
            "last_signal" to nullable(
                objectSchema(
                    listOf("ts", "action", "reason", "price"),
                    "ts" to integerType(),
                    "action" to stringType(),
                    "reason" to stringType(),
                    "price" to numberType(),
                ),
            ),
            "snapshot" to nullable(snapshotFull),
            "events" to JSONObject().put("type", "array").put("items", JSONObject().put("type", "object")).put("description", "Last 30 ControlStore events"),
        )
    }

    private fun buildPaths(): JSONObject {
        val paths = JSONObject()
        val err400 = jsonResp("Invalid JSON body or validation error", ref("Error"))
        val err401 = jsonResp("Missing or invalid token", ref("Error"))
        val err404 = jsonResp("Not found", ref("Error"))
        val err409 = jsonResp("Conflict or operation failed", ref("Error"))
        val err429 = jsonResp("Rate limit exceeded", ref("Error"))

        // --- system -------------------------------------------------------
        paths.put(
            "/v1/health",
            JSONObject().put(
                "get",
                op(
                    "system",
                    "Health check (no auth)",
                    "Public liveness probe. Does not require a token.",
                    responses = mapOf(
                        "200" to jsonResp("Service is up", ref("HealthResponse")),
                        "429" to err429,
                        "503" to jsonResp("Relay only: phone_offline — the app or tunnel is down", ref("Error")),
                    ),
                    security = JSONArray(),
                ),
            ),
        )
        paths.put(
            "/v1/openapi.json",
            JSONObject().put(
                "get",
                op(
                    "system",
                    "OpenAPI 3.1 description",
                    "Returns this OpenAPI document as JSON.",
                    responses = mapOf(
                        "200" to rawJsonResp("OpenAPI 3.1.0 document"),
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/guide",
            JSONObject().put(
                "get",
                op(
                    "system",
                    "Markdown agent guide",
                    "Concise markdown quickstart for AI agents, including the current base URL.",
                    responses = mapOf(
                        "200" to textResp("Markdown guide", "text/markdown"),
                        "401" to err401,
                    ),
                ),
            ),
        )

        // --- status / state ----------------------------------------------
        paths.put(
            "/v1/status",
            JSONObject().put(
                "get",
                op(
                    "status",
                    "Overall status",
                    "Runtime, EA/account snapshot summary, active bot and run phase, account, bot count, VPS mode and API metadata.",
                    responses = mapOf(
                        "200" to jsonResp("Status", ref("StatusResponse")),
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/state",
            JSONObject().put(
                "get",
                op(
                    "status",
                    "Live EA state, flags and events",
                    "Returns online state, control flags, risk guards, price alerts, last signal, snapshot and last 30 ControlStore events.",
                    params = listOf(
                        queryParam("full", "1/true to include quotes, bars and history in the snapshot", stringType()),
                    ),
                    responses = mapOf(
                        "200" to jsonResp("State", ref("StateResponse")),
                        "401" to err401,
                    ),
                ),
            ),
        )

        paths.put(
            "/v1/chart",
            JSONObject().put(
                "get",
                op(
                    "status",
                    "Candlestick bars from the MT5 EA feed",
                    "Sets the EA chart request (symbol, timeframe, count) and waits up to 3 s for a fresh matching snapshot. " +
                        "Works for any broker symbol the terminal can select (including Deriv synthetic indices). " +
                        "Returns 503 ea_offline when the EA is offline and 504 chart_timeout when no matching bars arrive in time.",
                    params = listOf(
                        queryParam("symbol", "Broker symbol (default: current chart selection or EA symbol)", stringType()),
                        queryParam(
                            "timeframe",
                            "M1, M5, M15, M30, H1, H4 or D1 (default: current selection, M15)",
                            enumOf(*CHART_TIMEFRAMES.toTypedArray()),
                        ),
                        queryParam("count", "Bars 1..240 (default: current selection, 160)", integerType()),
                    ),
                    responses = mapOf(
                        "200" to jsonResp("Chart bars", ref("ChartResponse")),
                        "400" to err400,
                        "401" to err401,
                        "503" to jsonResp("EA offline (ea_offline)", ref("Error")),
                        "504" to jsonResp("EA did not return matching chart bars in time (chart_timeout)", ref("Error")),
                    ),
                ),
            ),
        )

        // --- accounts -----------------------------------------------------
        paths.put(
            "/v1/accounts",
            JSONObject()
                .put(
                    "get",
                    op(
                        "accounts",
                        "List broker accounts",
                        "Returns the active login/server and saved profiles (passwords are never returned).",
                        responses = mapOf(
                            "200" to jsonResp("Accounts", ref("AccountsResponse")),
                            "401" to err401,
                        ),
                    ),
                )
                .put(
                    "post",
                    op(
                        "accounts",
                        "Save a broker account profile",
                        "Creates or updates a broker profile and refreshes runtime status. The password is stored on-device and never returned.",
                        requestBody = jsonBodyReq(ref("AccountCreateRequest")),
                        responses = mapOf(
                            "200" to jsonResp("Saved; accounts list returned", ref("AccountsResponse")),
                            "400" to err400,
                            "401" to err401,
                        ),
                    ),
                ),
        )
        paths.put(
            "/v1/accounts/switch",
            JSONObject().put(
                "post",
                op(
                    "accounts",
                    "Switch active broker account",
                    "Body: {\"id\":\"...\"} or {\"login\":\"...\",\"server\":\"...\"}. Requests a live MT5 restart with the selected profile.",
                    requestBody = jsonBodyReq(ref("AccountSwitchRequest")),
                    responses = mapOf(
                        "200" to jsonResp("Switch requested", ref("AccountSwitchResponse")),
                        "400" to err400,
                        "401" to err401,
                        "404" to err404,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/accounts/{id}",
            JSONObject().put(
                "delete",
                op(
                    "accounts",
                    "Delete a saved broker account profile",
                    "Removes a saved profile by its id (usually login_server, lowercase). Does not switch or disconnect the currently active account.",
                    params = listOf(pathParam("id", "Broker profile id")),
                    responses = mapOf(
                        "200" to jsonResp("Deleted; remaining accounts returned", ref("AccountDeleteResponse")),
                        "401" to err401,
                        "404" to err404,
                    ),
                ),
            ),
        )

        // --- bots ---------------------------------------------------------
        paths.put(
            "/v1/bots",
            JSONObject()
                .put(
                    "get",
                    op(
                        "bots",
                        "List bot templates and saved bots",
                        "Returns built-in templates (with parameter specs), saved instances, the active bot id and the current run state.",
                        responses = mapOf(
                            "200" to jsonResp("Bots", ref("BotsResponse")),
                            "401" to err401,
                        ),
                    ),
                )
                .put(
                    "post",
                    op(
                        "bots",
                        "Create or update a bot instance",
                        "Creates a bot from a built-in template or an uploaded expert (templateId 'custom'). Missing built-in params are filled from template defaults.",
                        requestBody = jsonBodyReq(ref("BotCreateRequest")),
                        responses = mapOf(
                            "200" to jsonResp("Saved bot", ref("BotResponse")),
                            "400" to err400,
                            "401" to err401,
                        ),
                    ),
                ),
        )
        paths.put(
            "/v1/bots/stop",
            JSONObject().put(
                "post",
                op(
                    "bots",
                    "Stop the active bot",
                    "Stops whichever bot is currently running/attached.",
                    responses = mapOf(
                        "200" to jsonResp("Stopped", ref("RunResponse")),
                        "401" to err401,
                        "409" to err409,
                    ),
                ),
            ),
        )
        val botPathParams = listOf(pathParam("id", "Bot instance id (or a built-in template id)"))
        paths.put(
            "/v1/bots/{id}",
            JSONObject()
                .put(
                    "get",
                    op(
                        "bots",
                        "Get a bot",
                        "Returns a saved instance by id, or the default instance for a built-in template id.",
                        params = botPathParams,
                        responses = mapOf(
                            "200" to jsonResp("Bot", ref("BotResponse")),
                            "401" to err401,
                            "404" to err404,
                        ),
                    ),
                )
                .put(
                    "put",
                    op(
                        "bots",
                        "Update a bot",
                        "Merges provided fields into a saved bot or built-in template default, then saves it.",
                        params = botPathParams,
                        requestBody = jsonBodyReq(ref("BotUpdateRequest"), required = false),
                        responses = mapOf(
                            "200" to jsonResp("Saved bot", ref("BotResponse")),
                            "400" to err400,
                            "401" to err401,
                            "404" to err404,
                        ),
                    ),
                )
                .put(
                    "patch",
                    op(
                        "bots",
                        "Patch a bot",
                        "Same as PUT: partial merge of name, expertName, symbol, period, params and accountId.",
                        params = botPathParams,
                        requestBody = jsonBodyReq(ref("BotUpdateRequest"), required = false),
                        responses = mapOf(
                            "200" to jsonResp("Saved bot", ref("BotResponse")),
                            "400" to err400,
                            "401" to err401,
                            "404" to err404,
                        ),
                    ),
                )
                .put(
                    "delete",
                    op(
                        "bots",
                        "Delete a saved bot",
                        "Deletes a bot instance from BotStore.",
                        params = botPathParams,
                        responses = mapOf(
                            "200" to jsonResp("Deleted", ref("DeleteResponse")),
                            "401" to err401,
                        ),
                    ),
                ),
        )
        paths.put(
            "/v1/bots/{id}/start",
            JSONObject().put(
                "post",
                op(
                    "bots",
                    "Start a bot",
                    "Applies optional overrides (symbol, period, params, accountId), saves the bot, and attaches it in MT5. Returns 409 if start fails.",
                    params = botPathParams,
                    requestBody = jsonBodyReq(ref("BotStartRequest"), required = false),
                    responses = mapOf(
                        "200" to jsonResp("Started", ref("StartBotResponse")),
                        "400" to err400,
                        "401" to err401,
                        "404" to err404,
                        "409" to err409,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/bots/{id}/stop",
            JSONObject().put(
                "post",
                op(
                    "bots",
                    "Stop a bot",
                    "Stops the bot run (id is accepted for symmetry; stop applies to the active run).",
                    params = botPathParams,
                    responses = mapOf(
                        "200" to jsonResp("Stopped", ref("RunResponse")),
                        "401" to err401,
                        "409" to err409,
                    ),
                ),
            ),
        )

        // --- experts ------------------------------------------------------
        paths.put(
            "/v1/experts",
            JSONObject()
                .put(
                    "get",
                    op(
                        "experts",
                        "List MQL5 experts",
                        "Refreshes and lists experts from the workspace library and built-in MT5Control.",
                        responses = mapOf(
                            "200" to jsonResp("Experts", ref("ExpertsResponse")),
                            "401" to err401,
                        ),
                    ),
                )
                .put(
                    "post",
                    op(
                        "experts",
                        "Upload MQL5 expert source",
                        "Body: {\"name\":\"MyEA\",\"source\":\"...\"}. Name must match ^[A-Za-z0-9_-]{1,40}\$; MT5Control cannot be overwritten. Max 512 KB.",
                        requestBody = jsonBodyReq(ref("ExpertUploadRequest")),
                        responses = mapOf(
                            "200" to jsonResp("Uploaded", ref("ExpertUploadResponse")),
                            "400" to err400,
                            "401" to err401,
                        ),
                    ),
                ),
        )
        val expertParams = listOf(pathParam("name", "Expert name, ^[A-Za-z0-9_-]{1,40}\$"))
        paths.put(
            "/v1/experts/{name}",
            JSONObject()
                .put(
                    "get",
                    op(
                        "experts",
                        "Read expert source",
                        "Returns the MQL5 source for a built-in or library expert.",
                        params = expertParams,
                        responses = mapOf(
                            "200" to jsonResp("Source", ref("ExpertSourceResponse")),
                            "400" to err400,
                            "401" to err401,
                            "404" to err404,
                        ),
                    ),
                )
                .put(
                    "put",
                    op(
                        "experts",
                        "Upload / replace expert source",
                        "Body: {\"source\":\"...\"}. Name must match ^[A-Za-z0-9_-]{1,40}\$; MT5Control cannot be overwritten. Max 512 KB.",
                        params = expertParams,
                        requestBody = jsonBodyReq(ref("ExpertUploadRequest")),
                        responses = mapOf(
                            "200" to jsonResp("Uploaded", ref("ExpertUploadResponse")),
                            "400" to err400,
                            "401" to err401,
                        ),
                    ),
                ),
        )
        paths.put(
            "/v1/experts/{name}/compile",
            JSONObject().put(
                "post",
                op(
                    "experts",
                    "Queue a compile job",
                    "Queues MetaEditor compilation for the expert. Poll GET /v1/jobs/{id} for state, compile_errors and compile_log_lines.",
                    params = expertParams,
                    responses = mapOf(
                        "200" to jsonResp("Job queued", ref("JobResponse")),
                        "400" to err400,
                        "401" to err401,
                        "404" to err404,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/experts/{name}/backtest",
            JSONObject().put(
                "post",
                op(
                    "experts",
                    "Queue a Strategy Tester backtest",
                    "Defaults: symbol EURUSD, period H1, model 0, from 2025.01.01, to 2025.06.01, deposit 10000, currency USD, leverage 100, visual false, inputs {}.",
                    params = expertParams,
                    requestBody = jsonBodyReq(ref("BacktestRequest"), required = false),
                    responses = mapOf(
                        "200" to jsonResp("Backtest queued", ref("JobResponse")),
                        "400" to err400,
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/backtests",
            JSONObject().put(
                "post",
                op(
                    "experts",
                    "Queue a Strategy Tester backtest by expert name",
                    "Same as POST /v1/experts/{name}/backtest, with 'expert' required in the body.",
                    requestBody = jsonBodyReq(ref("BacktestRequestWithExpert")),
                    responses = mapOf(
                        "200" to jsonResp("Backtest queued", ref("JobResponse")),
                        "400" to err400,
                        "401" to err401,
                    ),
                ),
            ),
        )

        // --- jobs ---------------------------------------------------------
        paths.put(
            "/v1/jobs",
            JSONObject().put(
                "get",
                op(
                    "jobs",
                    "List recent jobs",
                    "Refreshes job state and returns up to 30 jobs, newest first.",
                    responses = mapOf(
                        "200" to jsonResp("Jobs", ref("JobsResponse")),
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/jobs/{id}",
            JSONObject().put(
                "get",
                op(
                    "jobs",
                    "Get a job in full",
                    "Returns full job details including compile logs and, for finished backtests, the parsed report.",
                    params = listOf(pathParam("id", "Job id, e.g. job_1700000000000")),
                    responses = mapOf(
                        "200" to jsonResp("Job", ref("JobResponse")),
                        "401" to err401,
                        "404" to err404,
                    ),
                ),
            ),
        )

        // --- control ------------------------------------------------------
        paths.put(
            "/v1/control/pause",
            JSONObject().put(
                "post",
                op(
                    "control",
                    "Pause or resume new entries",
                    "Body: {\"paused\":true|false}. Sets ControlStore.setPauseEntries and returns flags.",
                    requestBody = jsonBodyReq(ref("ControlPauseRequest")),
                    responses = mapOf(
                        "200" to jsonResp("Flags", ref("FlagsResponse")),
                        "400" to err400,
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/control/kill-switch",
            JSONObject().put(
                "post",
                op(
                    "control",
                    "Engage or release the kill switch",
                    "Body: {\"enabled\":true|false}. Sets ControlStore.setKillSwitch and returns flags.",
                    requestBody = jsonBodyReq(ref("ControlKillRequest")),
                    responses = mapOf(
                        "200" to jsonResp("Flags", ref("FlagsResponse")),
                        "400" to err400,
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/control/close-all",
            JSONObject().put(
                "post",
                op(
                    "control",
                    "Request closing all positions",
                    "Increments close_all_seq so the EA closes every open position. Use with care.",
                    responses = mapOf(
                        "200" to jsonResp("Flags", ref("FlagsResponse")),
                        "401" to err401,
                    ),
                ),
            ),
        )

        // --- events / notifications --------------------------------------
        val eventParams = listOf(
            queryParam("since", "Only entries with id > since (default 0)", integerType()),
            queryParam("limit", "Newest N entries after since (default 50, max 200)", integerType()),
        )
        paths.put(
            "/v1/events",
            JSONObject().put(
                "get",
                op(
                    "notifications",
                    "Read events (alias of /v1/notifications)",
                    "Returns notification log entries with id > since, newest up to limit, in ascending id order, plus prefs.",
                    params = eventParams,
                    responses = mapOf(
                        "200" to jsonResp("Events", ref("EventsResponse")),
                        "400" to err400,
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/notifications",
            JSONObject().put(
                "get",
                op(
                    "notifications",
                    "Read notifications",
                    "Returns notification log entries with id > since, newest up to limit, in ascending id order, plus prefs.",
                    params = eventParams,
                    responses = mapOf(
                        "200" to jsonResp("Notifications", ref("EventsResponse")),
                        "400" to err400,
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/notifications/test",
            JSONObject().put(
                "post",
                op(
                    "notifications",
                    "Send a test notification",
                    "Calls NotificationCenter.sendTest to verify notification delivery.",
                    responses = mapOf(
                        "200" to jsonResp("Test sent", ref("OkResponse")),
                        "401" to err401,
                    ),
                ),
            ),
        )
        paths.put(
            "/v1/notifications/prefs",
            JSONObject()
                .put(
                    "get",
                    op(
                        "notifications",
                        "Read notification category preferences",
                        "Returns the current notification category preferences.",
                        responses = mapOf(
                            "200" to jsonResp("Preferences", ref("NotifPrefsResponse")),
                            "401" to err401,
                        ),
                    ),
                )
                .put(
                    "post",
                    op(
                        "notifications",
                        "Update notification category preferences",
                        "Body may contain any of trades, risk, bot, system booleans. Returns the resulting prefs.",
                        requestBody = jsonBodyReq(ref("NotifPrefsUpdate")),
                        responses = mapOf(
                            "200" to jsonResp("Preferences", ref("NotifPrefsResponse")),
                            "400" to err400,
                            "401" to err401,
                        ),
                    ),
                ),
        )

        paths.put(
            "/v1/kronos/forecast",
            JSONObject().put(
                "get",
                op(
                    "kronos",
                    "Kronos AI price forecast for a symbol/timeframe",
                    "Reads EA bars through the same chart wait logic and asks the Render-hosted Kronos service for a probabilistic forecast. " +
                        "Waits up to ~3 s for EA chart bars, then up to ~150 s for Kronos inference (cold starts can report 502 while the model loads). " +
                        "Returns forecast bars, p10/p90 close band, bias (bullish/bearish/neutral), expected change %, confidence, model and generated_at.",
                    params = listOf(
                        queryParam("symbol", "Broker symbol (defaults to current chart/EA symbol)", stringType()),
                        queryParam("timeframe", "M1, M5, M15, M30, H1, H4 or D1 (defaults to current selection)", enumOf(*CHART_TIMEFRAMES.toTypedArray())),
                        queryParam("count", "Historical bars to send, 1..240 (minimum 32 required)", integerType()),
                        queryParam("pred_len", "Forecast bars to generate, 1..120 (default 24)", integerType()),
                        queryParam("sample_count", "Monte Carlo samples, 1..8 (default 3)", integerType()),
                    ),
                    responses = mapOf(
                        "200" to jsonResp("Kronos forecast", ref("KronosForecastResponse")),
                        "400" to jsonResp("Invalid parameters or insufficient bars", ref("ErrorResponse")),
                        "401" to err401,
                        "502" to jsonResp("Kronos service unreachable or failed (kronos_failed)", ref("ErrorResponse")),
                        "503" to jsonResp("EA offline (ea_offline)", ref("ErrorResponse")),
                        "504" to jsonResp("EA did not return chart bars in time (chart_timeout)", ref("ErrorResponse")),
                    ),
                ),
            ),
        )

        paths.put(
            "/v1/kronos/accuracy",
            JSONObject().put(
                "get",
                op(
                    "kronos",
                    "Kronos forecast accuracy tracker",
                    "Returns persisted directional hit rate and mean absolute percentage error of past Kronos forecasts whose target bars have closed. " +
                        "Optionally filter by symbol and/or timeframe; omit both for all tracked symbols/timeframes.",
                    params = listOf(
                        queryParam("symbol", "Filter by broker symbol", stringType()),
                        queryParam("timeframe", "M1, M5, M15, M30, H1, H4 or D1", enumOf(*CHART_TIMEFRAMES.toTypedArray())),
                    ),
                    responses = mapOf(
                        "200" to jsonResp("Accuracy stats", ref("KronosAccuracyResponse")),
                        "400" to jsonResp("Invalid timeframe", ref("ErrorResponse")),
                        "401" to err401,
                    ),
                ),
            ),
        )

        return paths
    }

    // ---------------------------------------------------------------------
    // Small schema helpers
    // ---------------------------------------------------------------------

    private fun ref(name: String): JSONObject = JSONObject().put("\$ref", "#/components/schemas/$name")

    private fun arrayOf(items: JSONObject): JSONObject =
        JSONObject().put("type", "array").put("items", items)

    private fun nullable(schema: JSONObject): JSONObject =
        JSONObject().put("anyOf", JSONArray().put(schema).put(JSONObject().put("type", "null")))

    private fun stringType(desc: String? = null): JSONObject {
        val o = JSONObject().put("type", "string")
        if (desc != null) o.put("description", desc)
        return o
    }

    private fun booleanType(desc: String? = null): JSONObject {
        val o = JSONObject().put("type", "boolean")
        if (desc != null) o.put("description", desc)
        return o
    }

    private fun integerType(desc: String? = null): JSONObject {
        val o = JSONObject().put("type", "integer")
        if (desc != null) o.put("description", desc)
        return o
    }

    private fun numberType(): JSONObject = JSONObject().put("type", "number")

    private fun boolConst(v: Boolean): JSONObject = JSONObject().put("type", "boolean").put("const", v)
    private fun boolTrue(): JSONObject = boolConst(true)

    private fun stringMap(desc: String? = null): JSONObject {
        val o = JSONObject()
            .put("type", "object")
            .put("additionalProperties", JSONObject().put("type", "string"))
        if (desc != null) o.put("description", desc)
        return o
    }

    private fun enumOf(vararg values: String): JSONObject {
        val arr = JSONArray()
        for (v in values) arr.put(v)
        return JSONObject().put("type", "string").put("enum", arr)
    }

    private fun objectSchema(
        required: List<String>,
        vararg props: Pair<String, Any?>,
    ): JSONObject {
        val o = JSONObject()
        o.put("type", "object")
        val p = JSONObject()
        for ((k, v) in props) {
            if (v != null) p.put(k, v)
        }
        o.put("properties", p)
        if (required.isNotEmpty()) o.put("required", JSONArray(required))
        return o
    }

    private fun jsonResp(desc: String, schema: JSONObject = ref("OkResponse")): JSONObject {
        val media = JSONObject().put("schema", schema)
        val content = JSONObject().put("application/json", media)
        return JSONObject().put("description", desc).put("content", content)
    }

    private fun rawJsonResp(desc: String): JSONObject =
        jsonResp(desc, JSONObject().put("type", "object"))

    private fun textResp(desc: String, mediaType: String): JSONObject {
        val media = JSONObject().put("schema", JSONObject().put("type", "string"))
        val content = JSONObject().put(mediaType, media)
        return JSONObject().put("description", desc).put("content", content)
    }

    private fun pathParam(name: String, desc: String): JSONObject =
        JSONObject()
            .put("name", name)
            .put("in", "path")
            .put("required", true)
            .put("description", desc)
            .put("schema", JSONObject().put("type", "string"))

    private fun queryParam(name: String, desc: String, schema: JSONObject): JSONObject =
        JSONObject()
            .put("name", name)
            .put("in", "query")
            .put("required", false)
            .put("description", desc)
            .put("schema", schema)

    private fun jsonBodyReq(schema: JSONObject, required: Boolean = true): JSONObject =
        JSONObject()
            .put("required", required)
            .put(
                "content",
                JSONObject().put("application/json", JSONObject().put("schema", schema)),
            )

    private fun op(
        tag: String,
        summary: String,
        description: String,
        params: List<JSONObject> = emptyList(),
        requestBody: JSONObject? = null,
        responses: Map<String, JSONObject>,
        security: JSONArray? = null,
    ): JSONObject {
        val o = JSONObject()
        o.put("tags", JSONArray().put(tag))
        o.put("summary", summary)
        o.put("description", description)
        if (params.isNotEmpty()) {
            val pa = JSONArray()
            for (p in params) pa.put(p)
            o.put("parameters", pa)
        }
        if (requestBody != null) o.put("requestBody", requestBody)
        val r = JSONObject()
        for ((code, resp) in responses) r.put(code, resp)
        o.put("responses", r)
        if (security != null) o.put("security", security)
        return o
    }

    // ---------------------------------------------------------------------
    // Markdown guide
    // ---------------------------------------------------------------------

    fun guideMarkdown(baseUrl: String): String {
        val d = "${'$'}"
        val publicBase = RelayConfig.DEFAULT_RELAY_URL
        return """
# CrimsonDesk Agent API — quick guide

Public base (Render relay): `$publicBase/v1`
On-device / LAN fallback: `$baseUrl` (direct to the phone, no relay)

Auth: send `Authorization: Bearer <token>` (or `X-API-Key: <token>`) on every `/v1/*` request except `GET /v1/health`. Find the token in CrimsonDesk → Agent API. The relay forwards credentials to the phone and does not validate them itself. JSON keys are snake_case. Rate limit: 600 requests / 60 s.

## First calls
```bash
curl -s $publicBase/v1/health
curl -s -H "Authorization: Bearer ${d}{TOKEN}" $publicBase/v1/status
curl -s -H "Authorization: Bearer ${d}{TOKEN}" "$publicBase/v1/state?full=1"
```

If the phone app or its relay tunnel is down, the relay answers `HTTP 503` with `{"ok":false,"error":"phone_offline"}` (and `504` with `phone_timeout` if the phone does not answer in time). Use the on-device base when you are running on the phone itself.

## MT5 EA bridge (public)
The MetaTrader 5 expert calls the bridge, not the agent API. Public base: `$publicBase/mt5` (paths under `/mt5/*` are forwarded to the phone's bridge on port 8765 with the `/mt5` prefix stripped).

- Auth: `X-API-Key: <BRIDGE_TOKEN>` (the bridge token, different from the agent token).
- Health: `GET $publicBase/mt5/api/health`, state: `GET $publicBase/mt5/api/state`, commands: `POST $publicBase/mt5/api/commands`, heartbeat: `POST $publicBase/mt5/heartbeat` (or `/mt5/api/heartbeat`).
- The same `503 phone_offline` applies when the app is not reachable.

## Main workflow: upload → compile → backtest → run
1. **Upload MQL5 source** (name `^[A-Za-z0-9_-]{1,40}${'$'}`, not `MT5Control`):
   `PUT $baseUrl/v1/experts/MyEA` with `{"source":"<mql5 source>"}`.
2. **Compile**: `POST $baseUrl/v1/experts/MyEA/compile` → `job.id`.
   Poll `GET $baseUrl/v1/jobs/<job_id>` until `state` is `done` or `error`; check `compile_errors`, `compile_warnings`, `compile_log_lines`.
3. **Backtest** (Strategy Tester): `POST $baseUrl/v1/experts/MyEA/backtest` with
   `{"symbol":"EURUSD","period":"H1","model":0,"from":"2025.01.01","to":"2025.06.01","deposit":"10000","currency":"USD","leverage":"100","visual":false,"inputs":{"RiskPercent":"1.0"}}`.
   Poll the job; when `state` is `done`, `report` contains `net_profit`, `profit_factor`, `max_drawdown_pct`, `total_trades`, `win_rate_pct`, `sharpe_ratio`, `recovery_factor`, `deals` and `equity_curve`.
4. **Create a bot**: `POST $baseUrl/v1/bots` with `{"templateId":"custom","expertName":"MyEA","name":"My EA","symbol":"EURUSD","period":"M15","params":{"RiskPercent":"1.0"}}`.
   Built-in templates are listed by `GET $baseUrl/v1/bots`; omit `templateId`/`expertName` (or use a template id) to create from a template.
5. **Start**: `POST $baseUrl/v1/bots/<bot_id>/start` (optional body overrides `symbol`, `period`, `params`, `accountId`). Returns `run.phase` and `job_id`; a failed attach returns HTTP 409. Stop with `POST $baseUrl/v1/bots/<bot_id>/stop` or `POST $baseUrl/v1/bots/stop`.

## Inspect, accounts, events
- `GET $baseUrl/v1/status` — runtime, EA online state, snapshot summary, active bot/run, active account, VPS mode, API counters.
- `GET $baseUrl/v1/state?full=1` — flags, guards, price alerts, last signal, snapshot (quotes/bars/history with `full=1`), last 30 events.
- `GET $baseUrl/v1/chart?symbol=EURUSD&timeframe=M15&count=120` — asks the MT5 EA for its own broker feed bars (`{ok, symbol, timeframe, bars:[{t,o,h,l,c,v}]}`), waiting up to 3 s; `503 ea_offline` or `504 chart_timeout` when unavailable. Timeframes: M1, M5, M15, M30, H1, H4, D1; count 1..240.
- `GET $baseUrl/v1/accounts` — profile ids/logins/servers only. Add: `POST $baseUrl/v1/accounts` with `{"name":"Demo","login":"123","password":"...","server":"Broker-Demo"}`. Switch: `POST $baseUrl/v1/accounts/switch` with `{"id":"<profile_id>"}` or `{"login":"123","server":"Broker-Demo"}`.
- `GET $baseUrl/v1/experts`, `GET $baseUrl/v1/experts/<name>`, `GET $baseUrl/v1/jobs`, `GET $baseUrl/v1/jobs/<id>`.
- `GET $baseUrl/v1/notifications?since=<last_id>&limit=50` (alias `/v1/events`) — new entries with `id > since`, newest `limit` (max 200), ascending. Save the largest `id` as your next `since`. `POST $baseUrl/v1/notifications/prefs` with any of `trades`, `risk`, `bot`, `system` booleans. `POST $baseUrl/v1/notifications/test` sends a test notification.
- `GET $baseUrl/v1/kronos/forecast?symbol=EURUSD&timeframe=M15&pred_len=24&sample_count=3` — Kronos AI forecast from the Render-hosted service (uses EA chart bars; waits up to ~3 s for bars and up to ~150 s for inference). Returns `forecast:[{t,o,h,l,c,v}]`, `band:[{t,lo,hi}]` (p10/p90 close), `bias` (bullish/bearish/neutral), `expected_change_pct`, `confidence`, `model`, `generated_at`. Errors: 400 invalid params/insufficient bars, 503 `ea_offline`, 504 `chart_timeout`, 502 `kronos_failed`.
- `GET $baseUrl/v1/kronos/accuracy?symbol=EURUSD&timeframe=M15` — persisted forecast accuracy stats (`evaluated`, `direction_hit_rate`, `mae_pct`, `updated_at`); omit filters for all.
- Control: `POST $baseUrl/v1/control/pause` `{"paused":true}`, `POST $baseUrl/v1/control/kill-switch` `{"enabled":true}`, `POST $baseUrl/v1/control/close-all` (closes every open position — confirm first).

## Errors
Failures return `{"ok":false,"error":"..."}` with 400 (bad JSON/validation), 401 (auth), 404 (missing), 409 (bot start/stop failed or busy), 413 (body > 1 MB), 429 (rate limited), 500 (internal). Full spec: `GET $baseUrl/v1/openapi.json`.

## Safety
Demo accounts only. The token grants full control including trading. Never reveal the token in logs or chats; do not call close-all or switch accounts without explicit confirmation.
""".trimIndent()
    }
}
