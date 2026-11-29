# Retrofit / OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature
-keepattributes *Annotation*
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

# Hevy API DTOs (kotlinx.serialization) and the Retrofit service
-keep class com.jdluu.flexinsight.data.model.** { *; }
-keep class com.jdluu.flexinsight.data.api.** { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Hilt / WorkManager
-keep class dagger.hilt.** { *; }
-keep class * extends androidx.work.Worker
-keep class * extends androidx.work.CoroutineWorker

# ML Kit GenAI
-keep class com.google.mlkit.genai.** { *; }
-dontwarn com.google.mlkit.**
# ML Kit discovers its components reflectively through no-arg constructors. R8 removed them in
# release builds ("NoSuchMethodException: CommonComponentRegistrar.<init>"), which can leave
# ML Kit uninitialised.
-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }

# Preserve line numbers for crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
