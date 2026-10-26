package ir.madout2.v2kop

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder

enum class Conn { OFF, CONNECTING, ON, ERROR }

object VpnState {
    var conn by mutableStateOf(Conn.OFF)
    var error by mutableStateOf("")
    var startedAt by mutableLongStateOf(0L)
}

object Traffic {
    var downSpeed by mutableLongStateOf(0L)
    var upSpeed by mutableLongStateOf(0L)
    var sessionRx by mutableLongStateOf(0L)
    var sessionTx by mutableLongStateOf(0L)
    var sessionSec by mutableLongStateOf(0L)
    var totalRx by mutableLongStateOf(0L)
    var totalTx by mutableLongStateOf(0L)
    val histDown = mutableStateListOf<Long>()
    val histUp = mutableStateListOf<Long>()
}

data class Cfg(
    val id: Long,
    val name: String,
    val link: String,
    val proto: String,
    val host: String,
    val port: Int
)

class Built(val outbound: JSONObject, val host: String, val port: Int, val name: String)

fun b64(s: String): String {
    var t = s.trim().replace('-', '+').replace('_', '/')
    while (t.length % 4 != 0) t += "="
    return String(Base64.decode(t, Base64.DEFAULT))
}

fun parseLink(raw: String): Cfg? {
    val link = raw.trim()
    val b = ConfigBuilder.parse(link) ?: return null
    val proto = link.substringBefore("://").uppercase()
    val name = b.name.ifBlank { "${b.host}:${b.port}" }
    return Cfg(System.nanoTime(), name, link, proto, b.host, b.port)
}

fun loadCfgs(ctx: Context): List<Cfg> {
    val p = ctx.getSharedPreferences("v2kop", Context.MODE_PRIVATE)
    return try {
        val arr = JSONArray(p.getString("cfgs", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Cfg(
                o.getLong("id"), o.getString("name"), o.getString("link"),
                o.getString("proto"), o.getString("host"), o.getInt("port")
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}

fun saveCfgs(ctx: Context, list: List<Cfg>) {
    val arr = JSONArray()
    list.forEach { c ->
        arr.put(
            JSONObject()
                .put("id", c.id).put("name", c.name).put("link", c.link)
                .put("proto", c.proto).put("host", c.host).put("port", c.port)
        )
    }
    ctx.getSharedPreferences("v2kop", Context.MODE_PRIVATE)
        .edit().putString("cfgs", arr.toString()).apply()
}

suspend fun tcpPing(host: String, port: Int): Int = withContext(Dispatchers.IO) {
    try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), 3000) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Exception) {
        -1
    }
}

object ConfigBuilder {

    fun parse(link: String): Built? {
        val l = link.trim()
        return try {
            when (l.substringBefore("://", "").lowercase()) {
                "vless" -> vless(l)
                "vmess" -> vmess(l)
                "trojan" -> trojan(l)
                "ss" -> ss(l)
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun build(link: String): String? {
        val b = parse(link) ?: return null
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", "warning"))
        root.put(
            "dns",
            JSONObject().put("servers", JSONArray(listOf("1.1.1.1", "8.8.8.8", "9.9.9.9")))
        )
        val tun = JSONObject()
            .put("tag", "tun-in")
            .put("protocol", "tun")
            .put("settings", JSONObject().put("name", "xray0").put("mtu", 1500))
            .put(
                "sniffing",
                JSONObject().put("enabled", true)
                    .put("destOverride", JSONArray(listOf("http", "tls")))
            )
        root.put("inbounds", JSONArray().put(tun))
        root.put(
            "outbounds",
            JSONArray()
                .put(b.outbound)
                .put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
                .put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        )
        root.put(
            "routing",
            JSONObject().put("domainStrategy", "AsIs").put("rules", JSONArray())
        )
        return root.toString()
    }

    private fun frag(link: String): String {
        return try {
            URLDecoder.decode(link.substringAfter("#", ""), "UTF-8")
        } catch (e: Exception) {
            ""
        }
    }

    private fun qmap(link: String): Map<String, String> {
        val m = HashMap<String, String>()
        val s = link.substringBefore("#").substringAfter("?", "")
        if (s.isEmpty()) return m
        s.split("&").forEach { kv ->
            val k = kv.substringBefore("=")
            val v = if (kv.contains("=")) kv.substringAfter("=") else ""
            m[k] = try {
                URLDecoder.decode(v, "UTF-8")
            } catch (e: Exception) {
                v
            }
        }
        return m
    }

    private fun userHostPort(link: String): Triple<String, String, Int> {
        val body = link.substringAfter("://").substringBefore("#").substringBefore("?")
        val user = body.substringBeforeLast("@")
        val hp = body.substringAfterLast("@").trimEnd('/')
        val host = hp.substringBeforeLast(":").trim('[', ']')
        val port = hp.substringAfterLast(":").toInt()
        return Triple(user, host, port)
    }

    private fun hostList(h: String): JSONArray {
        return JSONArray(h.split(",").map { it.trim() }.filter { it.isNotEmpty() })
    }

    private fun stream(q: Map<String, String>, host: String, defSec: String): JSONObject {
        val net = (q["type"] ?: "tcp").lowercase().ifEmpty { "tcp" }
        val sec = (q["security"] ?: defSec).lowercase().ifEmpty { defSec }
        val network = when (net) {
            "h2" -> "http"
            "splithttp" -> "xhttp"
            else -> net
        }
        val hostH = q["host"] ?: ""
        val path = (q["path"] ?: "/").ifEmpty { "/" }
        val st = JSONObject()
        st.put("network", network)

        when (network) {
            "ws" -> {
                val ws = JSONObject().put("path", path)
                if (hostH.isNotEmpty()) ws.put("headers", JSONObject().put("Host", hostH))
                st.put("wsSettings", ws)
            }
            "grpc" -> {
                st.put(
                    "grpcSettings",
                    JSONObject()
                        .put("serviceName", q["serviceName"] ?: "")
                        .put("multiMode", (q["mode"] ?: "") == "multi")
                )
            }
            "httpupgrade" -> {
                st.put("httpupgradeSettings", JSONObject().put("path", path).put("host", hostH))
            }
            "xhttp" -> {
                st.put(
                    "xhttpSettings",
                    JSONObject().put("path", path).put("host", hostH)
                        .put("mode", (q["mode"] ?: "auto").ifEmpty { "auto" })
                )
            }
            "http" -> {
                st.put(
                    "httpSettings",
                    JSONObject().put("path", path).put("host", hostList(hostH))
                )
            }
            "kcp" -> {
                val k = JSONObject()
                    .put("header", JSONObject().put("type", q["headerType"] ?: "none"))
                val seed = q["seed"] ?: ""
                if (seed.isNotEmpty()) k.put("seed", seed)
                st.put("kcpSettings", k)
            }
            "tcp" -> {
                if ((q["headerType"] ?: "none") == "http") {
                    val req = JSONObject()
                        .put("path", JSONArray(listOf(path)))
                        .put("headers", JSONObject().put("Host", hostList(hostH)))
                    st.put(
                        "tcpSettings",
                        JSONObject().put(
                            "header",
                            JSONObject().put("type", "http").put("request", req)
                        )
                    )
                }
            }
        }

        val sni = q["sni"]?.takeIf { it.isNotEmpty() }
            ?: hostH.takeIf { it.isNotEmpty() && !it.contains(",") }
            ?: host

        if (sec == "tls") {
            st.put("security", "tls")
            val t = JSONObject().put("serverName", sni)
            val fp = q["fp"] ?: ""
            if (fp.isNotEmpty()) t.put("fingerprint", fp)
            val alpn = q["alpn"] ?: ""
            if (alpn.isNotEmpty()) t.put("alpn", JSONArray(alpn.split(",")))
            st.put("tlsSettings", t)
        } else if (sec == "reality") {
            st.put("security", "reality")
            st.put(
                "realitySettings",
                JSONObject()
                    .put("serverName", sni)
                    .put("fingerprint", (q["fp"] ?: "").ifEmpty { "chrome" })
                    .put("publicKey", q["pbk"] ?: "")
                    .put("shortId", q["sid"] ?: "")
                    .put("spiderX", q["spx"] ?: "")
            )
        } else {
            st.put("security", "none")
        }
        return st
    }

    private fun vless(link: String): Built {
        val q = qmap(link)
        val (id, host, port) = userHostPort(link)
        val user = JSONObject()
            .put("id", id)
            .put("encryption", (q["encryption"] ?: "none").ifEmpty { "none" })
        val flow = q["flow"] ?: ""
        if (flow.isNotEmpty()) user.put("flow", flow)
        val s = JSONObject().put(
            "vnext",
            JSONArray().put(
                JSONObject().put("address", host).put("port", port)
                    .put("users", JSONArray().put(user))
            )
        )
        val o = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put("settings", s)
            .put("streamSettings", stream(q, host, "none"))
        return Built(o, host, port, frag(link))
    }

    private fun vmess(link: String): Built {
        val j = JSONObject(b64(link.substringAfter("://").substringBefore("#")))
        val host = j.getString("add")
        val port = j.get("port").toString().trim().toInt()
        val path = j.optString("path", "")
        val q = HashMap<String, String>()
        q["type"] = j.optString("net", "tcp").ifEmpty { "tcp" }
        q["headerType"] = j.optString("type", "none")
        q["host"] = j.optString("host", "")
        q["path"] = path.ifEmpty { "/" }
        q["serviceName"] = path
        q["security"] = if (j.optString("tls", "") == "tls") "tls" else "none"
        q["sni"] = j.optString("sni", "")
        q["alpn"] = j.optString("alpn", "")
        q["fp"] = j.optString("fp", "")
        val user = JSONObject()
            .put("id", j.getString("id"))
            .put("alterId", j.optInt("aid", 0))
            .put("security", j.optString("scy", "auto").ifEmpty { "auto" })
        val s = JSONObject().put(
            "vnext",
            JSONArray().put(
                JSONObject().put("address", host).put("port", port)
                    .put("users", JSONArray().put(user))
            )
        )
        val o = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vmess")
            .put("settings", s)
            .put("streamSettings", stream(q, host, "none"))
        return Built(o, host, port, j.optString("ps", ""))
    }

    private fun trojan(link: String): Built {
        val q = qmap(link)
        val (pw, host, port) = userHostPort(link)
        val s = JSONObject().put(
            "servers",
            JSONArray().put(
                JSONObject().put("address", host).put("port", port)
                    .put("password", URLDecoder.decode(pw, "UTF-8"))
            )
        )
        val o = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "trojan")
            .put("settings", s)
            .put("streamSettings", stream(q, host, "tls"))
        return Built(o, host, port, frag(link))
    }

    private fun ss(link: String): Built {
        var body = link.substringAfter("://").substringBefore("#").substringBefore("?")
        if (!body.contains("@")) body = b64(body)
        var user = body.substringBeforeLast("@")
        val hp = body.substringAfterLast("@").trimEnd('/')
        user = if (user.contains(":")) URLDecoder.decode(user, "UTF-8") else b64(user)
        val method = user.substringBefore(":")
        val pw = user.substringAfter(":")
        val host = hp.substringBeforeLast(":").trim('[', ']')
        val port = hp.substringAfterLast(":").toInt()
        val s = JSONObject().put(
            "servers",
            JSONArray().put(
                JSONObject().put("address", host).put("port", port)
                    .put("method", method).put("password", pw)
            )
        )
        val o = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "shadowsocks")
            .put("settings", s)
            .put("streamSettings", JSONObject().put("network", "tcp").put("security", "none"))
        return Built(o, host, port, frag(link))
    }
}
