# WorkManager opens its Room database by reflection on every app start;
# without these R8 strips the constructor and release builds crash at launch.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }

# Keep kotlinx.serialization companions
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# sherpa-onnx: the JNI layer reads these Kotlin config classes by field name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
