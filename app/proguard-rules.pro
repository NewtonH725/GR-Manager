# Keep kotlinx.serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.grmanager.**$$serializer { *; }
-keepclassmembers class com.grmanager.** {
    *** Companion;
}
-keepclasseswithmembers class com.grmanager.** {
    kotlinx.serialization.KSerializer serializer(...);
}
