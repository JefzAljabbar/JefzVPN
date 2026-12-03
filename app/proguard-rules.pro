# Aturan ProGuard/R8 khusus JefzVPN.
-keep class com.jefz.jefzvpn.core.** { *; }
-keepattributes *Annotation*

# JNI hev-socks5-tunnel: nama kelas harus tetap (RegisterNatives)
-keep class hev.htproxy.TProxyService { *; }
-keep class hev.htproxy.TProxyService$Companion { *; }
-keepclasseswithmembers class * { native <methods>; }
