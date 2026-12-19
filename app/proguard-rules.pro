# R8 Optimization & Keep Rules
# Keep kotlinx.serialization models and generated serializers intact under R8 full mode
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.SerializationKt

-keep @kotlinx.serialization.Serializable class com.aperture.app.data.remote.model.** { *; }
-keep,includedescriptorclasses class com.aperture.app.data.remote.model.**$$serializer { *; }
-keepclassmembers class com.aperture.app.data.remote.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.aperture.app.data.remote.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep @kotlinx.serialization.Serializable class com.aperture.app.data.provider.** { *; }
-keep,includedescriptorclasses class com.aperture.app.data.provider.**$$serializer { *; }
-keepclassmembers class com.aperture.app.data.provider.** {
    *** Companion;
}
-keepclasseswithmembers class com.aperture.app.data.provider.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Conscrypt optional warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Firebase Firestore cloud models & Credential Manager under R8 full mode
-keep class com.aperture.app.data.cloud.** { *; }
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId <fields>;
    @com.google.firebase.firestore.ServerTimestamp <fields>;
}
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**

