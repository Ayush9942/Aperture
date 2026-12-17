# R8 Full-Mode Optimization & Keep Rules
-repackageclasses 'a'
-allowaccessmodification

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.aperture.app.data.remote.model.**$$serializer { *; }
-keepclassmembers class com.aperture.app.data.remote.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.aperture.app.data.remote.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aperture.app.data.provider.**$$serializer { *; }
-keepclassmembers class com.aperture.app.data.provider.** {
    *** Companion;
}
-keepclasseswithmembers class com.aperture.app.data.provider.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Conscrypt / Play Services optional warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
