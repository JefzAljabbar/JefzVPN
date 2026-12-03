package com.jefz.jefzvpn.core

import android.util.Base64
import com.google.gson.JsonParser
import java.net.URI
import java.net.URLDecoder
import java.util.UUID

/**
 * Mem-parsing link share config (hasil scan QR atau paste) menjadi [ServerConfig].
 * Mendukung tiga skema: vmess://, vless://, trojan://
 */
object ConfigParser {

    class ParseException(message: String) : Exception(message)

    fun parse(rawLink: String): ServerConfig {
        val link = rawLink.trim()
        return when {
            link.startsWith("vmess://", ignoreCase = true) -> parseVmess(link)
            link.startsWith("vless://", ignoreCase = true) -> parseVless(link)
            link.startsWith("trojan://", ignoreCase = true) -> parseTrojan(link)
            else -> throw ParseException("Skema link tidak dikenali. Gunakan vmess://, vless://, atau trojan://")
        }
    }

    private fun parseVmess(link: String): ServerConfig {
        val b64 = link.removePrefix("vmess://").removePrefix("VMESS://")
        val jsonStr = try {
            String(Base64.decode(b64, Base64.DEFAULT))
        } catch (e: Exception) {
            throw ParseException("Base64 vmess tidak valid: ${e.message}")
        }
        val obj = JsonParser.parseString(jsonStr).asJsonObject

        fun field(name: String, default: String = "") =
            if (obj.has(name) && !obj.get(name).isJsonNull) obj.get(name).asString else default

        val netStr = field("net", "tcp").lowercase()
        val network = when (netStr) {
            "ws" -> Network.WS
            "grpc" -> Network.GRPC
            else -> Network.TCP
        }
        val tlsStr = field("tls", "")

        return ServerConfig(
            id = UUID.randomUUID().toString(),
            remark = field("ps", "VMess Server"),
            protocol = Protocol.VMESS,
            address = field("add"),
            port = field("port", "443").toIntOrNull() ?: 443,
            uuidOrPassword = field("id"),
            network = network,
            path = field("path", "/"),
            host = field("host", field("sni")),
            tls = tlsStr.equals("tls", ignoreCase = true),
            sni = field("sni", field("host")),
            alterId = field("aid", "0").toIntOrNull() ?: 0,
            security = field("scy", "auto")
        )
    }

    private fun parseVless(link: String): ServerConfig = parseUriStyle(link, Protocol.VLESS)

    private fun parseTrojan(link: String): ServerConfig = parseUriStyle(link, Protocol.TROJAN)

    /** vless:// dan trojan:// memakai format URI standar: scheme://userinfo@host:port?query#remark */
    private fun parseUriStyle(link: String, protocol: Protocol): ServerConfig {
        val uri = try {
            URI(link)
        } catch (e: Exception) {
            throw ParseException("Format link tidak valid: ${e.message}")
        }
        val userInfo = uri.userInfo ?: throw ParseException("UUID/password tidak ditemukan pada link")
        val query = parseQuery(uri.rawQuery ?: "")
        val remark = uri.rawFragment?.let { URLDecoder.decode(it, "UTF-8") } ?: protocol.name

        val netStr = query["type"] ?: "tcp"
        val network = when (netStr.lowercase()) {
            "ws" -> Network.WS
            "grpc" -> Network.GRPC
            "httpupgrade" -> Network.HTTPUPGRADE
            else -> Network.TCP
        }
        val security = query["security"] ?: "tls"

        return ServerConfig(
            id = UUID.randomUUID().toString(),
            remark = remark,
            protocol = protocol,
            address = uri.host ?: throw ParseException("Host tidak ditemukan"),
            port = if (uri.port != -1) uri.port else 443,
            uuidOrPassword = userInfo,
            network = network,
            path = query["path"]?.let { URLDecoder.decode(it, "UTF-8") } ?: "/",
            host = query["host"] ?: "",
            tls = security.equals("tls", ignoreCase = true) || security.equals("reality", ignoreCase = true),
            sni = query["sni"] ?: (query["host"] ?: ""),
            allowInsecure = query["allowInsecure"] == "1"
        )
    }

    private fun parseQuery(raw: String): Map<String, String> =
        raw.split("&")
            .filter { it.isNotBlank() }
            .mapNotNull {
                val idx = it.indexOf('=')
                if (idx == -1) null else {
                    val k = it.substring(0, idx)
                    val v = URLDecoder.decode(it.substring(idx + 1), "UTF-8")
                    k to v
                }
            }.toMap()

    /** Membangun kembali link share dari [ServerConfig], dipakai untuk fitur export/bagikan. */
    fun toLink(config: ServerConfig): String {
        fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val net = config.network.name.lowercase()
        return when (config.protocol) {
            Protocol.TROJAN, Protocol.VLESS -> {
                val scheme = if (config.protocol == Protocol.TROJAN) "trojan" else "vless"
                val sb = StringBuilder()
                sb.append("$scheme://${config.uuidOrPassword}@${config.address}:${config.port}")
                sb.append("?type=$net")
                if (config.protocol == Protocol.VLESS) sb.append("&encryption=none")
                sb.append("&security=${if (config.tls) "tls" else "none"}")
                if (config.network != Network.TCP || config.path != "/") sb.append("&path=${enc(config.path)}")
                if (config.host.isNotBlank()) sb.append("&host=${enc(config.host)}")
                if (config.sni.isNotBlank()) sb.append("&sni=${enc(config.sni)}")
                if (config.allowInsecure) sb.append("&allowInsecure=1")
                sb.append("#${enc(config.remark)}")
                sb.toString()
            }
            Protocol.VMESS -> {
                val json = org.json.JSONObject().apply {
                    put("v", "2")
                    put("ps", config.remark)
                    put("add", config.address)
                    put("port", config.port.toString())
                    put("id", config.uuidOrPassword)
                    put("aid", config.alterId.toString())
                    put("scy", config.security)
                    put("net", net)
                    put("type", "none")
                    put("host", config.host)
                    put("path", config.path)
                    put("tls", if (config.tls) "tls" else "")
                    put("sni", config.sni)
                }
                "vmess://" + Base64.encodeToString(json.toString().toByteArray(), Base64.NO_WRAP)
            }
        }
    }
}
