# Pulseboard release rules.
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn org.jetbrains.annotations.**

# kotlinx.serialization generated serializers
-keepclassmembers class com.pulseboard.analytics.data.api.** {
    *** Companion;
}
-keepclasseswithmembers class com.pulseboard.analytics.data.api.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.pulseboard.analytics.data.api.**$$serializer { *; }

# Retrofit
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
