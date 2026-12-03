package com.jefz.jefzvpn.vpn;

/** JNI ke libjefztun.so (wrapper di atas hev-socks5-tunnel). */
public class NativeTun {
    static {
        System.loadLibrary("jefztun");
    }

    /** @return 0 jika berhasil. Berjalan di thread native sendiri. */
    public static native int start(String configPath, int tunFd);

    public static native void stop();
}
