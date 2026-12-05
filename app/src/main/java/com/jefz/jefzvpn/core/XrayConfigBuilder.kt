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

    fun build(config: ServerConfig, debug: Boolean = false, yt: ServerConfig? = null): String {
        val root = JSONObject()
        // access log dimatikan: menulis 1 baris per koneksi memakan I/O tanpa manfaat saat berjalan normal.
        root.put(
            "log",
            if (debug) JSONObject().put("loglevel", "info")
            else JSONObject().put("loglevel", "error").put("access", "none")
        )

        // Inbound lokal yang dibaca hev-socks5-tunnel
        val inbound = JSONObject().apply {
            put("tag", "socks-in")
            put("port", SOCKS_PORT)
            put("listen", "127.0.0.1")
            put("protocol", "socks")
            put("settings", JSONObject().put("udp", true))
            // Sniffing routeOnly: dipakai untuk routing per domain (server YouTube) dan log debug;
            // tujuan koneksi tetap IP asli.
            if (debug || yt != null) {
                put(
                    "sniffing",
                    JSONObject().put("enabled", true)
                        .put("destOverride", JSONArray().put("http").put("tls"))
                        .put("routeOnly", true)
                )
            }
        }
        root.put("inbounds", JSONArray().put(inbound))

        val outbound = proxyOutbound(config, "proxy")
        val direct = JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
        }
        // DNS di-hijack di dalam xray: UDP:53 dari TUN dijawab oleh DNS internal xray, yang
        // bertanya ke resolver lewat TCP di dalam tunnel (bukan UDP, karena banyak server
        // trojan/CDN tidak meneruskan UDP). Tanpa blok "dns" xray memakai resolver sistem
        // yang tidak berfungsi di Android -> semua query timeout.
        val dnsOut = JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
        }
        val dnsServers = JSONArray()
        // Hostname server tunnel itu sendiri harus di-resolve langsung (bukan lewat tunnel,
        // yang belum tersambung -> deadlock).
        listOfNotNull(config, yt).forEach { c ->
            if (!c.address.matches(Regex("^[0-9.]+$")) && !c.address.contains(":")) {
                dnsServers.put(
                    JSONObject().put("address", "localhost")
                        .put("domains", JSONArray().put("full:" + c.address))
                )
            }
        }
        // Jangan pakai 1.1.1.1: server berbasis Cloudflare Worker tidak bisa connect ke IP
        // Cloudflare (dibalas HTTP error -> "failed to read response length").
        // DoH (HTTP/2) memakai 1 koneksi tunnel yang dipakai ulang untuk semua query, jauh lebih hemat
        // daripada membuka koneksi WS baru per query (3-4 RTT). tcp:// hanya cadangan bila DoH gagal.
        dnsServers.put("https://8.8.8.8/dns-query").put("tcp://9.9.9.9")
        root.put(
            "dns",
            JSONObject().put("servers", dnsServers).put("queryStrategy", "UseIPv4")
        )
        val block = JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
        }
        val outbounds = JSONArray().put(outbound).put(direct).put(dnsOut).put(block)
        if (yt != null) outbounds.put(proxyOutbound(yt, "yt-proxy"))
        root.put("outbounds", outbounds)
        root.put(
            "routing",
            JSONObject().apply {
                put("domainStrategy", "AsIs")
                put(
                    "rules",
                    JSONArray()
                        .put(
                            JSONObject().apply {
                                put("type", "field")
                                put("inboundTag", JSONArray().put("socks-in"))
                                put("network", "udp")
                                put("port", "53")
                                put("outboundTag", "dns-out")
                            }
                        )
                        // YouTube/Google Video lewat server khusus (IP keluar yang tidak diblokir
                        // "Sign in to confirm you're not a bot"). Butuh sniffing untuk mengenali domain.
                        .also { rules ->
                            if (yt != null) {
                                rules.put(
                                    JSONObject().apply {
                                        put("type", "field")
                                        put("inboundTag", JSONArray().put("socks-in"))
                                        put(
                                            "domain",
                                            JSONArray()
                                                .put("domain:youtube.com").put("domain:youtu.be")
                                                .put("domain:googlevideo.com").put("domain:ytimg.com")
                                                .put("domain:ggpht.com").put("domain:youtube-nocookie.com")
                                                .put("domain:ytstatic.com").put("full:youtubei.googleapis.com")
                                                .put("full:yt3.googleusercontent.com")
                                        )
                                        put("outboundTag", "yt-proxy")
                                    }
                                )
                            }
                        }
                        // Jaringan lokal (LAN) tidak perlu lewat tunnel.
                        .put(
                            JSONObject().apply {
                                put("type", "field")
                                put(
                                    "ip",
                                    JSONArray().put("10.0.0.0/8").put("172.16.0.0/12")
                                        .put("192.168.0.0/16").put("127.0.0.0/8").put("169.254.0.0/16")
                                )
                                put("outboundTag", "direct")
                            }
                        )
                        // Semua UDP selain DNS (QUIC, NTP, STUN, dll.) diblok: worker tidak bisa meneruskan
                        // UDP, jadi tiap paket hanya membuka koneksi tunnel sia-sia dan aplikasi lebih
                        // cepat fallback ke TCP.
                        .put(
                            JSONObject().apply {
                                put("type", "field")
                                put("inboundTag", JSONArray().put("socks-in"))
                                put("network", "udp")
                                put("outboundTag", "block")
                            }
                        )
                )
            }
        )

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

    private fun proxyOutbound(c: ServerConfig, tag: String): JSONObject = JSONObject().apply {
        put("tag", tag)
        put("protocol", c.protocol.name.lowercase())
        put("settings", buildProtocolSettings(c))
        put("streamSettings", buildStreamSettings(c))
    }

    // Format flat (Xray 25+/26): address/port/id langsung di settings. Format lama
    // (vnext/servers) sudah dihapus dan menyebabkan "Trojan server address is not set".
    private fun buildProtocolSettings(c: ServerConfig): JSONObject = when (c.protocol) {
        Protocol.VMESS -> JSONObject().apply {
            put("address", c.address)
            put("port", c.port)
            put("id", c.uuidOrPassword)
            put("security", c.security)
        }
        Protocol.VLESS -> JSONObject().apply {
            put("address", c.address)
            put("port", c.port)
            put("id", c.uuidOrPassword)
            put("encryption", "none")
        }
        Protocol.TROJAN -> JSONObject().apply {
            put("address", c.address)
            put("port", c.port)
            put("password", c.uuidOrPassword)
        }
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
                    // Sidik jari TLS Chrome (uTLS): handshake mirip browser asli.
                    put("fingerprint", "chrome")
                    if (c.network == Network.WS || c.network == Network.HTTPUPGRADE) {
                        put("alpn", JSONArray().put("http/1.1"))
                    }
                }
            )
        }

        when (c.network) {
            Network.WS -> stream.put(
                "wsSettings", JSONObject().apply {
                    put("path", c.path.ifBlank { "/" })
                    if (c.host.isNotBlank()) put("headers", JSONObject().put("Host", c.host))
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
