# R8 is on for release builds. Everything below is reached reflectively, which the shrinker has no
# way to see for itself.

# Line numbers in crash reports, without leaking the original file names.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Moshi reads these annotations and the generated adapters at runtime.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, AnnotationDefault
-keep class com.squareup.moshi.** { *; }
-keep class ai.onnxruntime.** { *; }
-keep class com.k2fsa.sherpa.onnx.OfflineTts** { *; }
-keep class com.k2fsa.sherpa.onnx.GenerationConfig { *; }
-keep class com.k2fsa.sherpa.onnx.GeneratedAudio { *; }
-keep class com.hiosdra.hreader.adapter.tts.npu.SherpaSentenceCollector { *; }
-keep @com.squareup.moshi.JsonQualifier @interface *
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
# The reflective adapter factory serialises these, so their metadata, property names and enum constants have to survive.
-keep class kotlin.Metadata { *; }
-keep class com.hiosdra.hreader.core.application.observability.SyncPerformanceRecord { *; }
-keep class com.hiosdra.hreader.core.application.sync.SyncHealthSnapshot { *; }
-keep class com.hiosdra.hreader.core.application.sync.SyncRunSummary { *; }
-keep class com.hiosdra.hreader.core.application.sync.SyncFeedStatus { *; }
-keepclassmembers enum com.hiosdra.hreader.** { <fields>; }

# Wire models are built from JSON by property name, never constructed by the app.
-keep class com.hiosdra.hreader.adapter.backend.**.dto.** { *; }
-keep class com.hiosdra.hreader.adapter.ai.openrouter.** { *; }

-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
    public static *** wtf(...);
}

# Retrofit resolves service interfaces and their generic return types reflectively.
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>

# OkHttp references optional platform classes that are simply absent on Android.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Room instantiates the generated implementation by name.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**

# WorkManager constructs workers from the class name stored in its own database.
-keep class * extends androidx.work.ListenableWorker { *; }

-dontwarn org.jsoup.**

# The embedding request is a lite protobuf, whose runtime finds message fields by name.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
-dontwarn com.google.auto.value.**
-dontwarn com.google.protobuf.Internal$ProtoMethodMayReturnNull
-dontwarn com.google.protobuf.Internal$ProtoNonnullApi
-dontwarn com.google.protobuf.ProtoField
-dontwarn com.google.protobuf.ProtoPresenceBits
-dontwarn com.google.protobuf.ProtoPresenceCheckedField
