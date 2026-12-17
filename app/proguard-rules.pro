# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.aperture.app.data.remote.model.**$$serializer { *; }
-keepclassmembers class com.aperture.app.data.remote.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.aperture.app.data.remote.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aperture.app.domain.model.**$$serializer { *; }
-keepclassmembers class com.aperture.app.domain.model.** {
    *** Companion;
}
