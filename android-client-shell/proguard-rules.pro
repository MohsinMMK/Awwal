# Awwal release shrinker rules — keep streaming models, Room, and Ktor client intact.

-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*
-renamesourcefileattribute SourceFile

# BuildConfig (gateway URL + mock fallback flags)
-keep class com.universal.messenger.BuildConfig { *; }

# Kotlinx Serialization — AgentFrame, SDUI envelopes, gateway DTOs
-keep @kotlinx.serialization.Serializable class com.universal.messenger.** { *; }
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontnote kotlinx.serialization.AnnotationsKt

# Ktor client + SSE
-keep class io.ktor.** { *; }
-keep class io.ktor.util.** { *; }
-keep class io.ktor.client.** { *; }
-keep class io.ktor.http.** { *; }
-keep class io.ktor.serialization.** { *; }
-dontwarn io.ktor.**

# AndroidX Security / Tink compile-time annotations
-dontwarn com.google.errorprone.annotations.**

# OkHttp (Ktor engine)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Room persistence
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao class *
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-dontwarn androidx.room.paging.**

# Coroutines service loaders
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Compose runtime (reflection used by preview tooling in debug only; harmless keep)
-dontwarn androidx.compose.**