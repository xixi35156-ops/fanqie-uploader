# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.fanqie.uploader.data.model.**$$serializer { *; }
-keepclassmembers class com.fanqie.uploader.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.fanqie.uploader.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep WebView JavaScript bridge methods
-keepclassmembers class com.fanqie.uploader.upload.FanqieWebBridge {
    @android.webkit.JavascriptInterface <methods>;
}
