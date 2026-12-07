# ForgeLab AI Terminal R8 / ProGuard Rules
-keep class com.forgelab.aiterminal.terminal.NativePtyBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.forgelab.aiterminal.data.model.**$$serializer { *; }
-keepclassmembers class com.forgelab.aiterminal.data.model.** {
    *** Companion;
}

# OkHttp & JSch
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.bouncycastle.**
-keep class com.jcraft.jsch.** { *; }
