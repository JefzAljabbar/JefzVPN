package com.jefz.jefzvpn.core

/** Protokol tunnel yang didukung JefzVPN. */
enum class Protocol { VMESS, VLESS, TROJAN }

/** Jenis transport jaringan yang didukung. */
enum class Network { WS, TCP, GRPC, HTTPUPGRADE }

/**
 * Representasi satu profil server. Dibuat dari link (vmess://, vless://, trojan://)
 * atau diisi manual lewat form.
 */
data class ServerConfig(
    val id: String,
    val remark: String,
    val protocol: Protocol,
    val address: String,
    val port: Int,
    val uuidOrPassword: String,
    val network: Network = Network.WS,
    val path: String = "/",
    val host: String = "",
    val tls: Boolean = true,
    val sni: String = "",
    val allowInsecure: Boolean = false,
    // Khusus VMess
    val alterId: Int = 0,
    val security: String = "auto"
) {
    val displayName: String
        get() = remark.ifBlank { "$address:$port" }
}
