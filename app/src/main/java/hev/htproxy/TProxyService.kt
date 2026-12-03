package hev.htproxy

/**
 * Jembatan JNI ke hev-socks5-tunnel. Nama package/kelas HARUS hev.htproxy.TProxyService
 * (cocok dengan -DPKGNAME/-DCLSNAME saat build NDK).
 */
@Suppress("FunctionName")
class TProxyService {
    companion object {
        init {
            System.loadLibrary("hev-socks5-tunnel")
        }

        @JvmStatic external fun TProxyStartService(configPath: String, fd: Int)
        @JvmStatic external fun TProxyStopService()
        @JvmStatic external fun TProxyGetStats(): LongArray?
    }
}
