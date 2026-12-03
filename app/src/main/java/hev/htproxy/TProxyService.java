package hev.htproxy;

/**
 * Jembatan JNI ke hev-socks5-tunnel. Nama package/kelas HARUS hev.htproxy.TProxyService
 * dan method-nya static native (cocok dengan RegisterNatives di hev-jni.c).
 * Sengaja ditulis dalam Java, bukan Kotlin, supaya signature native-nya pasti sama.
 */
public class TProxyService {
    static {
        System.loadLibrary("hev-socks5-tunnel");
    }

    public static native void TProxyStartService(String configPath, int fd);

    public static native void TProxyStopService();

    public static native long[] TProxyGetStats();
}
