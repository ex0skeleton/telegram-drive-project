# TDLib native JNI and generated Java API classes must be preserved
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-keep class io.github.tdlibandroid.ktx.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.teledrive.app.**$$serializer { *; }
-keepclassmembers class com.teledrive.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.teledrive.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
