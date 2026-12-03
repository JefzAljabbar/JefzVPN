# Aturan ProGuard/R8 khusus JefzVPN.
-keep class com.jefz.jefzvpn.core.** { *; }
-keepattributes *Annotation*

# JNI wrapper
-keep class com.jefz.jefzvpn.vpn.NativeTun { *; }
-keepclasseswithmembers class * { native <methods>; }
