# Add project specific ProGuard rules here.
-keep class com.yg.ocvault.data.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
