package com.jefz.jefzvpn.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Membangun config.json untuk Xray-core dari satu [ServerConfig].
 * Inbound: SOCKS5 di 127.0.0.1:10808 (dipakai hev-socks5-tunnel untuk meneruskan trafik dari VpnService).
 * Outbound: menyesuaikan protocol/network/tls dari config yang dipilih user.
 *
 * freedom/direct outbound ditambahkan untuk domain lokal supaya tidak semua trafik
 * dipaksa lewat tunnel (mengurangi ping untuk request yang tidak perlu).
 */
object XrayConfigBuilder {

    const val SOCKS_PORT = 10808

    fun build(config: ServerConfig): String {
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", "warning"))

        // Inbound lokal yang dibaca hev-socks5-tunnel
        val inbound = JSONObject().apply {
            put("tag", "socks-in")
            put("port", SOCKS_PORT)
            put("listen", "127.0.0.1")
            put("protocol", "socks")
            put("settings", JSONObject().put("udp", true))
        }
        root.put("inbounds", JSONArray().put(inbound))

        val outbound = JSONObject().apply {
            put("tag", "proxy")
            put("protocol", config.protocol.name.lowercase())
            put("settings", buildProtocolSettings(config))
            put("streamSettings", buildStreamSettings(config))
        }
        val direct = JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
        }
        // DNS di-hijack di dalam xray dan dikirim lewat TCP (lewat tunnel). Banyak server
        // trojan/CDN tidak meneruskan UDP, sehingga DNS UDP biasa = "terhubung tapi tidak ada internet".
        val dnsOut = JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
            put(
                "settings",
                JSONObject().put("network", "tcp").put("address", "1.1.1.1").put("port", 53)
            )
        }
        root.put("outbounds", JSONArray().put(outbound).put(direct).put(dnsOut))
        root.put(
            "routing",
            JSONObject().apply {
                put("domainStrategy", "AsIs")
                put(
                    "rules",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "field")
                            put("inboundTag", JSONArray().put("socks-in"))
                            put("network", "udp")
                            put("port", "53")
                            put("outboundTag", "dns-out")
                        }
                    )
                )
            }
        )

        // Mux mempercepat multiplexing koneksi -> mengurangi overhead handshake berulang
        root.put(
            "policy",
            JSONObject().put(
                "levels",
                JSONObject().put(
                    "0",
                    JSONObject().put("bufferSize", 512)
                )
            )
        )

        return root.toString()
    }

    private fun buildProtocolSettings(c: ServerConfig): JSONObject = when (c.protocol) {
        Protocol.VMESS -> JSONObject().put(
            "vnext", JSONArray().put(
                JSONObject().apply {
                    put("address", c.address)
                    put("port", c.port)
                    put(
                        "users", JSONArray().put(
                            JSONObject().apply {
                                put("id", c.uuidOrPassword)
                                put("alterId", c.alterId)
                                put("security", c.security)
                            }
                        )
                    )
                }
            )
        )
        Protocol.VLESS -> JSONObject().put(
            "vnext", JSONArray().put(
                JSONObject().apply {
                    put("address", c.address)
                    put("port", c.port)
                    put(
                        "users", JSONArray().put(
                            JSONObject().apply {
                                put("id", c.uuidOrPassword)
                                put("encryption", "none")
                            }
                        )
                    )
                }
            )
        )
        Protocol.TROJAN -> JSONObject().put(
            "servers", JSONArray().put(
                JSONObject().apply {
                    put("address", c.address)
                    put("port", c.port)
                    put("password", c.uuidOrPassword)
                }
            )
        )
    }

    private fun buildStreamSettings(c: ServerConfig): JSONObject {
        val stream = JSONObject()
        val netName = when (c.network) {
            Network.WS -> "ws"
            Network.GRPC -> "grpc"
            Network.HTTPUPGRADE -> "httpupgrade"
            Network.TCP -> "tcp"
        }
        stream.put("network", netName)
        stream.put("security", if (c.tls) "tls" else "none")
        // TCP_NODELAY: kirim segmen kecil langsung (tanpa Nagle) -> latensi lebih rendah
        stream.put("sockopt", JSONObject().put("tcpNoDelay", true))

        if (c.tls) {
            stream.put(
                "tlsSettings", JSONObject().apply {
                    put("serverName", c.sni.ifBlank { c.address })
                    put("allowInsecure", c.allowInsecure)
                }
            )
        }

        when (c.network) {
            Network.WS -> stream.put(
                "wsSettings", JSONObject().apply {
                    put("path", c.path.ifBlank { "/" })
                    if (c.host.isNotBlank()) {
                        put("headers", JSONObject().put("Host", c.host))
                    }
                }
            )
            Network.GRPC -> stream.put(
                "grpcSettings", JSONObject().put("serviceName", c.path.removePrefix("/"))
            )
            Network.HTTPUPGRADE -> stream.put(
                "httpupgradeSettings", JSONObject().apply {
                    put("path", c.path.ifBlank { "/" })
                    if (c.host.isNotBlank()) put("host", c.host)
                }
            )
            Network.TCP -> { /* default, tidak perlu settings tambahan */ }
        }
        return stream
    }
}
