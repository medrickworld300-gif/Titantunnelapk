-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**

# kotlinx.serialization
-keepclassmembers class com.titan.tunnel.** {
    *** Companion;
}
-keepclasseswithmembers class com.titan.tunnel.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Moteurs natifs (gomobile)
-keep class go.** { *; }
-keep class libv2ray.** { *; }
-keep class libbox.** { *; }
-keep class libXray.** { *; }
