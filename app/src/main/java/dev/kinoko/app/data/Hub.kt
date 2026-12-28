package dev.kinoko.app.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Where an HTTP request to the computer goes now, with this device's token. */
class Route(val url: String, val token: String, val client: OkHttpClient)

/** A paired computer: where it is, and this device's token for it. */
data class Hub(
    val url: String,
    val token: String,
    val device: String,
    val lan: Lan? = null,
    val label: String? = null,
) {
    /** Stable key identifying this paired PC. */
    val id: String get() = url.trimEnd('/')
    val host: String get() = url.substringAfter("://").substringBefore('/')

    /** The machine's name (omarchy from omarchy.tail1.ts.net), or the whole address when it is an IP. */
    val shortHost: String get() = host.substringBefore(':').let { h -> if (h.any(Char::isLetter) && h.contains('.')) h.substringBefore('.') else h }
    val displayName: String get() = label?.takeIf { it.isNotBlank() } ?: shortHost
    val ws: String get() = url.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/v1/ws"

    fun toJson(): JSONObject = JSONObject().apply {
        put("url", url)
        put("token", token)
        put("device", device)
        if (lan != null) put("lan", JSONObject().put("url", lan.url).put("pin", lan.pin))
        if (!label.isNullOrBlank()) put("label", label)
    }

    companion object {
        fun fromJson(o: JSONObject): Hub? {
            val url = o.optStringOrNull("url") ?: return null
            val token = o.optStringOrNull("token") ?: return null
            val lanObj = o.optJSONObject("lan")
            val lan = if (lanObj != null) {
                val u = lanObj.optStringOrNull("url")
                val p = lanObj.optStringOrNull("pin")
                if (u != null && p != null) Lan(u, p) else null
            } else null
            return Hub(url, token, o.optString("device", ""), lan, o.optStringOrNull("label"))
        }
    }
}

/** Paired computers, kept encrypted (Android Keystore), with seamless migration from single-hub storage. */
class HubStore(context: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        "hub",
        MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun loadAll(): List<Hub> {
        val raw = prefs.getString("hubs_v2", null)
        if (!raw.isNullOrBlank()) {
            val list = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Hub::fromJson) }
            }.getOrDefault(emptyList())
            if (list.isNotEmpty()) return list
        }
        return listOfNotNull(loadLegacy())
    }

    fun load(): Hub? = loadAll().firstOrNull()

    private fun loadLegacy(): Hub? {
        val url = prefs.getString("url", null) ?: return null
        val token = prefs.getString("token", null) ?: return null
        val lanUrl = prefs.getString("lanUrl", null)
        val pin = prefs.getString("lanPin", null)
        return Hub(url, token, prefs.getString("device", "") ?: "", if (lanUrl != null && pin != null) Lan(lanUrl, pin) else null)
    }

    fun saveAll(hubs: List<Hub>) {
        val arr = JSONArray().apply { hubs.forEach { put(it.toJson()) } }
        val first = hubs.firstOrNull()
        prefs.edit()
            .putString("hubs_v2", arr.toString())
            .putString("url", first?.url)
            .putString("token", first?.token)
            .putString("device", first?.device)
            .putString("lanUrl", first?.lan?.url)
            .putString("lanPin", first?.lan?.pin)
            .apply()
    }

    fun save(hub: Hub) {
        val current = loadAll().filterNot { it.id == hub.id }
        saveAll(listOf(hub) + current)
    }

    fun clear() = prefs.edit().clear().apply()
}

sealed interface Connection {
    data object Offline : Connection
    data class Connecting(val attempt: Int) : Connection
    /** `local`: over the local network (the computer's own certificate), not Tailscale. */
    data class Online(val version: String, val local: Boolean = false) : Connection
    /** The computer no longer knows this device: pair again. */
    data object Unpaired : Connection
}

val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.SECONDS) // a WebSocket waits as long as it likes
    .pingInterval(25, TimeUnit.SECONDS) // a dead connection (a tunnel, a lift) is noticed soon
    .build()

/** Fetches a small image file from a paired hub's `/v1/file` endpoint (authenticated by device token). */
suspend fun fetchHubFile(route: Route, agentId: String, path: String): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val qa = URLEncoder.encode(agentId, "UTF-8")
        val qp = URLEncoder.encode(path, "UTF-8")
        val req = Request.Builder()
            .url("${route.url}/v1/file?agent=$qa&path=$qp")
            .header("Authorization", "Bearer ${route.token}")
            .build()
        route.client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) null else res.body?.bytes()?.takeIf { it.isNotEmpty() }
        }
    }.getOrNull()
}

/** Why the computer could not be reached, in words that say what to do. */
fun unreachable(url: String, e: Throwable): String {
    val host = url.substringAfter("://").substringBefore('/').substringBefore(':')
    if (e is javax.net.ssl.SSLException) return "The computer at $host did not prove it is yours (its certificate is not the one in the code). Get a new code: kinoko serve pair"
    if (Regex("""^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)""").containsMatchIn(host))
        return "Can't reach $host: that is the computer's address on its home network. Join that Wi-Fi, or, from anywhere, turn Tailscale on in the computer (tailscale up), restart kinoko serve and scan a new code."
    return if (host.endsWith(".ts.net")) "Can't reach $host. Is Tailscale on in this device? The computer is shared with your tailnet only (or run `kinoko serve --funnel`)."
    else "Can't reach $host: ${e.message ?: e.javaClass.simpleName}"
}

/** Trades a pairing code for a token. */
suspend fun pair(link: PairingLink, device: String): Result<Hub> = withContext(Dispatchers.IO) {
    runCatching {
        val local = link.lan?.let { lan -> runCatching { exchange(lan.url, pinnedClient(http, lan), link, device) }.getOrNull() }
        local ?: try {
            exchange(link.url, http, link, device)
        } catch (e: java.io.IOException) {
            error(unreachable(link.url, e))
        }
    }
}

/** "Forget this computer": tells the computer first, best effort. */
suspend fun unpair(hub: Hub): Boolean = withContext(Dispatchers.IO) {
    val quick = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()
    val routes = listOfNotNull(hub.lan?.let { it.url to pinnedClient(quick, it) }, hub.url to quick)
    routes.any { (base, client) ->
        runCatching {
            val request = Request.Builder().url("$base/v1/device").header("Authorization", "Bearer ${hub.token}").delete().build()
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }
}

private fun exchange(base: String, client: OkHttpClient, link: PairingLink, device: String): Hub {
    val body = JSONObject().put("code", link.code).put("name", device).toString().toRequestBody("application/json".toMediaType())
    client.newCall(Request.Builder().url("$base/v1/pair").post(body).build()).execute().use { res ->
        val json = JSONObject(res.body?.string().orEmpty().ifBlank { "{}" })
        if (!res.isSuccessful) error(json.optString("error").ifBlank { "the computer said ${res.code}" })
        return Hub(link.url, json.getString("token"), json.optJSONObject("device")?.optString("name") ?: device, Lan.from(json.optJSONObject("lan")) ?: link.lan)
    }
}

/**
 * The live connection to one paired computer: one WebSocket, reopened with backoff when it drops,
 * thread-safe across OkHttp callbacks and Main.
 */
class HubClient(private val scope: CoroutineScope) {
    private val lock = Any()
    private val _connection = MutableStateFlow<Connection>(Connection.Offline)
    val connection: StateFlow<Connection> = _connection
    private val _incoming = MutableSharedFlow<Incoming>(extraBufferCapacity = 4096)
    val incoming: SharedFlow<Incoming> = _incoming

    private var socket: WebSocket? = null
    private var hub: Hub? = null
    @Volatile var route: Route? = null
        private set
    private var viaLan = true
    private var retry: Job? = null
    private var attempt = 0
    private var seq = 0

    fun connect(target: Hub) = synchronized(lock) {
        hub = target
        attempt = 0
        viaLan = true
        retry?.cancel()
        retry = null
        openLocked()
    }

    fun update(target: Hub) = synchronized(lock) {
        if (hub != null) hub = target
    }

    fun nudge() = synchronized(lock) {
        if (_connection.value is Connection.Online || hub == null || _connection.value is Connection.Unpaired) return
        if (socket != null) return
        retry?.cancel()
        retry = null
        openLocked()
    }

    fun disconnect() = synchronized(lock) {
        hub = null
        route = null
        retry?.cancel()
        retry = null
        socket?.close(1000, "bye")
        socket = null
        _connection.value = Connection.Offline
    }

    fun send(message: JSONObject): String? = synchronized(lock) {
        val id = message.optString("id").ifBlank { "m${++seq}" }
        message.put("id", id)
        if (socket?.send(message.toString()) == true) id else null
    }

    private fun openLocked() {
        val target = hub ?: return
        socket?.cancel()
        socket = null
        _connection.value = Connection.Connecting(attempt)
        val lan = target.lan?.takeIf { viaLan }
        val request = Request.Builder().url(lan?.ws ?: target.ws).header("Authorization", "Bearer ${target.token}").build()
        val client = if (lan != null) pinnedClient(http, lan) else http
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = synchronized(lock) {
                if (webSocket !== socket) return
                attempt = 0
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val active = synchronized(lock) { webSocket === socket }
                if (!active) return
                val msg = Incoming.parse(text) ?: return
                if (msg is Incoming.Hello) {
                    route = Route(lan?.url ?: target.url, target.token, client)
                    _connection.value = Connection.Online(msg.version, local = lan != null)
                }
                _incoming.tryEmit(msg)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = synchronized(lock) {
                if (webSocket !== socket) return
                socket = null
                if (response?.code == 401) {
                    _connection.value = Connection.Unpaired
                    return
                }
                if (lan != null) {
                    viaLan = false
                    openLocked()
                    return
                }
                laterLocked()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = synchronized(lock) {
                if (webSocket !== socket) return
                socket = null
                if (hub != null) laterLocked()
            }
        })
    }

    private fun laterLocked() {
        route = null
        if (hub == null) return
        viaLan = true
        attempt++
        _connection.value = Connection.Connecting(attempt)
        retry?.cancel()
        retry = scope.launch {
            delay(minOf(15_000L, 1_000L shl minOf(attempt - 1, 4)))
            synchronized(lock) {
                retry = null
                if (hub != null && socket == null) openLocked()
            }
        }
    }
}
