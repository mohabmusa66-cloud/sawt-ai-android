# Keep kotlinx.serialization metadata for runtime command parsing
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.sawtai.agent.model.**$$serializer { *; }
-keepclassmembers class com.sawtai.agent.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.sawtai.agent.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
