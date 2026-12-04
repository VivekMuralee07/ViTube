package com.vitube.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * A hidden browser page (never shown) used for two things YouTube only does in JavaScript:
 * - [PoToken]: YouTube's own "are you a bot?" check (BotGuard), which proves the app is a real
 *   browser so YouTube serves videos even when it is suspicious of the connection.
 * - [Solver]: the signature puzzles in stream URLs of YouTube's TV and mobile-web players
 *   (yt-dlp's solver, bundled in assets/ejs).
 */
@SuppressLint("SetJavaScriptEnabled", "StaticFieldLeak")
object WebJs {
    private var app: Context? = null
    private var web: WebView? = null
    private var loaded: CompletableDeferred<Unit>? = null
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val ids = AtomicInteger(0)
    internal val blobs = ConcurrentHashMap<String, String>()
    internal val lock = Mutex()
    private var defaultHttp: OkHttpClient? = null

    /** Client the page's network requests go through (switched to mobile data when needed). */
    @Volatile internal var http: OkHttpClient? = null

    fun init(context: Context, client: OkHttpClient) {
        app = context.applicationContext
        defaultHttp = client
    }

    val available get() = app != null

    internal fun client(): OkHttpClient = Cellular.override.get() ?: defaultHttp ?: OkHttpClient()

    private class Bridge {
        @JavascriptInterface fun done(id: Int, value: String) { pending.remove(id)?.complete(value) }
        @JavascriptInterface fun fail(id: Int, message: String) { pending.remove(id)?.completeExceptionally(IllegalStateException(message)) }
        @JavascriptInterface fun blob(key: String): String = blobs[key].orEmpty()

        /** POST to YouTube's BotGuard endpoints. */
        @JavascriptInterface fun post(url: String, body: String): String {
            val req = Request.Builder().url(url)
                .header("User-Agent", NetworkDownloader.USER_AGENT)
                .header("x-goog-api-key", "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw")
                .header("x-user-agent", "grpc-web-javascript/0.1")
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .post(body.toRequestBody("application/json+protobuf".toMediaType()))
                .build()
            (http ?: client()).newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code} for $url")
                return r.body.string()
            }
        }

        @JavascriptInterface fun get(url: String): String {
            val req = Request.Builder().url(url).header("User-Agent", NetworkDownloader.USER_AGENT).build()
            (http ?: client()).newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code} for $url")
                return r.body.string()
            }
        }
    }

    private suspend fun page(): WebView {
        val ctx = app ?: error("Not initialised")
        val (view, wait) = withContext(Dispatchers.Main) {
            val existing = web
            if (existing != null) return@withContext existing to loaded!!
            val done = CompletableDeferred<Unit>()
            val v = WebView(ctx)
            v.settings.javaScriptEnabled = true
            v.settings.domStorageEnabled = true
            v.settings.userAgentString = NetworkDownloader.USER_AGENT
            v.addJavascriptInterface(Bridge(), "VtBridge")
            v.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { done.complete(Unit) }
            }
            v.loadDataWithBaseURL("https://www.youtube.com/", "<!DOCTYPE html><html><head></head><body></body></html>", "text/html", "utf-8", null)
            web = v; loaded = done
            v to done
        }
        withTimeout(15_000) { wait.await() }
        return view
    }

    /** Runs [body] (the inside of an async JS function) on the page and returns its result as text. */
    suspend fun run(body: String, timeoutMs: Long = 30_000): String {
        val view = page()
        val id = ids.incrementAndGet()
        val result = CompletableDeferred<String>()
        pending[id] = result
        val script = "(async()=>{$body\n})().then(v=>VtBridge.done($id,String(v)),e=>VtBridge.fail($id,String((e&&e.stack)||e)));"
        withContext(Dispatchers.Main) { view.evaluateJavascript(script, null) }
        return try { withTimeout(timeoutMs) { result.await() } } finally { pending.remove(id) }
    }

    /** Throws the page away (after an error), so the next use starts clean. */
    suspend fun reset() = withContext(Dispatchers.Main) {
        web?.destroy(); web = null; loaded = null
        PoToken.forget(); Solver.forget()
    }

    internal fun asset(name: String): String = app!!.assets.open(name).bufferedReader().use { it.readText() }
}

/** Proof-of-origin tokens from YouTube's BotGuard check, run in [WebJs]. */
object PoToken {
    @Volatile private var expires = 0L
    private var madeWith: OkHttpClient? = null

    internal fun forget() { expires = 0L }

    private const val INIT = """
window.vt = window.vt || {};
const b64 = s => Uint8Array.from(atob(s.replace(/-/g,'+').replace(/_/g,'/').replace(/\./g,'=')), c => c.charCodeAt(0));
const KEY = 'O43z0dpjhgX20SCx4KAo';
const raw = JSON.parse(VtBridge.post('https://www.youtube.com/api/jnn/v1/Create', JSON.stringify([KEY])));
let data = [];
if (raw.length > 1 && typeof raw[1] === 'string') data = JSON.parse(new TextDecoder().decode(b64(raw[1]).map(b => b + 97)));
else if (raw.length && typeof raw[0] === 'object') data = raw[0];
const wrappedScript = data[1], wrappedUrl = data[2], program = data[4], globalName = data[5];
let js = Array.isArray(wrappedScript) ? wrappedScript.find(v => v && typeof v === 'string') : null;
if (!js) {
  const u = Array.isArray(wrappedUrl) ? wrappedUrl.find(v => v && typeof v === 'string') : null;
  if (!u) throw new Error('No BotGuard interpreter');
  js = VtBridge.get(u.startsWith('//') ? 'https:' + u : u);
}
new Function(js)();
const vm = globalThis[globalName];
if (!vm || !vm.a) throw new Error('BotGuard unavailable');
let gotFns;
const fns = new Promise(r => { gotFns = r; });
const noop = () => {};
vm.a(program, (snapshot) => gotFns(snapshot), true, undefined, noop, [[], []], undefined, false, [noop, noop, noop, noop, noop]);
const timeout = (ms, what) => new Promise((_, j) => setTimeout(() => j(new Error(what + ' timed out')), ms));
const snapshot = await Promise.race([fns, timeout(10000, 'BotGuard')]);
const signal = [];
const bg = await Promise.race([new Promise(res => snapshot(res, [undefined, undefined, signal, undefined])), timeout(10000, 'Snapshot')]);
const it = JSON.parse(VtBridge.post('https://www.youtube.com/api/jnn/v1/GenerateIT', JSON.stringify([KEY, bg])));
if (!it[0] || typeof signal[0] !== 'function') throw new Error('No integrity token');
const minter = await signal[0](b64(it[0]));
if (typeof minter !== 'function') throw new Error('No minter');
vt.mint = async id => {
  const u = await minter(new TextEncoder().encode(id));
  let s = ''; for (const x of u) s += String.fromCharCode(x);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_');
};
return it[1] || 21600;
"""

    /** Tokens bound to each of [bindings] (a video id for the player request, visitor data for streams). */
    suspend fun mint(bindings: List<String>): List<String> = WebJs.lock.withLock {
        try {
            // The page's requests go over the same connection as the video request (Wi-Fi or mobile data),
            // and a token made over one connection isn't reused on the other.
            val http = WebJs.client()
            if (http !== madeWith) expires = 0L
            WebJs.http = http
            if (System.currentTimeMillis() > expires) {
                madeWith = http
                val ttl = WebJs.run(INIT, 45_000).toLongOrNull() ?: 21600
                expires = System.currentTimeMillis() + (ttl - 600).coerceAtLeast(300) * 1000
            }
            val out = JSONArray(WebJs.run("return JSON.stringify(await Promise.all(${JSONArray(bindings)}.map(x => vt.mint(x))));"))
            List(out.length()) { out.getString(it) }
        } catch (e: Throwable) {
            expires = 0L
            throw e
        }
    }
}

/** Solves the signature ("sig") and throttling ("n") puzzles in stream URLs, using YouTube's player script. */
object Solver {
    private var playerUrl: String? = null
    private var playerAt = 0L
    private var sts: Int? = null
    private var libLoaded = false

    internal fun forget() { libLoaded = false }

    class Player(val url: String, val sts: Int?)

    /** The current player script (downloaded once and kept), and its signature timestamp. */
    suspend fun player(): Player = withContext(Dispatchers.IO) {
        val known = playerUrl
        if (known != null && System.currentTimeMillis() - playerAt < 6 * 3600_000) return@withContext Player(known, sts)
        val http = WebJs.client()
        val iframe = http.newCall(Request.Builder().url("https://www.youtube.com/iframe_api").header("User-Agent", NetworkDownloader.USER_AGENT).build())
            .execute().use { it.body.string() }
        val id = Regex("""player\\?/([0-9a-fA-F]{8})\\?/""").find(iframe)?.groupValues?.get(1) ?: error("No player version")
        val url = "https://www.youtube.com/s/player/$id/tv-player-ias.vflset/tv-player-ias.js"
        if (WebJs.blobs["player:$url"] == null) {
            val js = http.newCall(Request.Builder().url(url).header("User-Agent", NetworkDownloader.USER_AGENT).build())
                .execute().use { r -> if (!r.isSuccessful) error("Player script HTTP ${r.code}"); r.body.string() }
            WebJs.blobs.keys.filter { it.startsWith("player:") }.forEach { WebJs.blobs.remove(it) }
            WebJs.blobs["player:$url"] = js
            sts = Regex("""(?:signatureTimestamp|sts)\s*:\s*(\d{5})""").find(js)?.groupValues?.get(1)?.toIntOrNull()
        }
        playerUrl = url; playerAt = System.currentTimeMillis()
        Player(url, sts)
    }

    /** Answers for each challenge, as maps from challenge to solution for "n" and "sig". */
    suspend fun solve(player: Player, n: Collection<String>, sig: Collection<String>): Pair<Map<String, String>, Map<String, String>> {
        if (n.isEmpty() && sig.isEmpty()) return emptyMap<String, String>() to emptyMap()
        if (!libLoaded) {
            WebJs.blobs["ejs:lib"] = WebJs.asset("ejs/lib.min.js")
            WebJs.blobs["ejs:core"] = WebJs.asset("ejs/core.min.js")
        }
        val requests = JSONArray().apply {
            if (n.isNotEmpty()) put(JSONObject().put("type", "n").put("challenges", JSONArray(n.toList())))
            if (sig.isNotEmpty()) put(JSONObject().put("type", "sig").put("challenges", JSONArray(sig.toList())))
        }
        val raw = WebJs.lock.withLock {
            WebJs.http = WebJs.client()
            WebJs.run("""
window.vt = window.vt || {};
if (typeof jsc !== 'function') {
  (0, eval)(VtBridge.blob('ejs:lib'));
  Object.assign(globalThis, lib);
  (0, eval)(VtBridge.blob('ejs:core'));
}
const url = ${JSONObject.quote(player.url)};
const requests = $requests;
vt.pre = vt.pre || {};
const input = vt.pre[url]
  ? { type: 'preprocessed', preprocessed_player: vt.pre[url], requests }
  : { type: 'player', player: VtBridge.blob('player:' + url), requests, output_preprocessed: true };
const out = await jsc(input);
if (out.preprocessed_player) vt.pre = { [url]: out.preprocessed_player };
delete out.preprocessed_player;
return JSON.stringify(out);
""", 60_000)
        }
        libLoaded = true
        val out = JSONObject(raw)
        if (out.optString("type") == "error") error("Solver: ${out.optString("error")}")
        val responses = out.optJSONArray("responses") ?: JSONArray()
        var i = 0
        fun next(): Map<String, String> {
            val r = responses.optJSONObject(i++) ?: return emptyMap()
            if (r.optString("type") == "error") return emptyMap()
            val d = r.optJSONObject("data") ?: return emptyMap()
            return d.keys().asSequence().associateWith { d.getString(it) }
        }
        val nOut = if (n.isNotEmpty()) next() else emptyMap()
        val sigOut = if (sig.isNotEmpty()) next() else emptyMap()
        return nOut to sigOut
    }
}
