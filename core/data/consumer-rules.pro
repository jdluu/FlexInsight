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

# WorkManager
-keep class * extends androidx.work.Worker
-keep class * extends androidx.work.CoroutineWorker

# ML Kit GenAI
-keep class com.google.mlkit.genai.** { *; }
-dontwarn com.google.mlkit.**

# Structured output reads @Generable classes and their fields by reflection.
-keep @com.google.mlkit.genai.schema.annotations.Generable class * { *; }
