#############################################
# General / Debugging
#############################################

#-keepattributes SourceFile,LineNumberTable
#-renamesourcefileattribute SourceFile

-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-dontobfuscate


#############################################
# Kotlin / Coroutines / Serialization
#############################################

-keep class kotlin.** { *; }
-dontwarn kotlin.**

-keep class kotlinx.** { *; }

# Serializable Companion handling
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

-keep class kotlinx.serialization.** { *; }
-keep interface kotlinx.serialization.internal.GeneratedSerializer { *; }
-keepclassmembers class * implements kotlinx.serialization.internal.GeneratedSerializer {
	*** typeParametersSerializers(...);
	*** childSerializers(...);
}
-keepclassmembers interface kotlinx.serialization.internal.GeneratedSerializer {
	*** typeParametersSerializers(...);
	*** childSerializers(...);
}
            
#############################################
# Core App / Extensions
#############################################

-keep class ani.dantotsu.** { *; }
-keep class ani.dantotsu.download.DownloadsManager { *; }

-keep class eu.kanade.** { *; }
-keep class uy.kohesive.injekt.** { *; }

-keepclassmembers class uy.kohesive.injekt.api.FullTypeReference {
    <init>(...);
}

#############################################
# Firebase
#############################################

# MAX MERGE FINAL-PORT C6 (upstream 00f0cb32): keep NanoHTTPD — used by
# CastProxyServer and the tachiyomi HttpServer model, and bundled by anime
# extensions / local proxy servers that R8 cannot trace statically.
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**
-keep class org.nanohttpd.** { *; }
-dontwarn org.nanohttpd.**

# Not Firebase itself (no Firebase library is a dependency): ML Kit pulls in
# firebase-components and registers through it by reflection
# (com.google.mlkit.common.internal.CommonComponentRegistrar implements
# com.google.firebase.components.ComponentRegistrar). Keep it whole.
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**

#############################################
# Networking (OkHttp + Okio)
#############################################

-keep class okhttp3.** { *; }
-dontwarn okhttp3.**

-keep class okio.** { *; }
-dontwarn okio.**

-keep class com.squareup.zstd.** { *; }
-dontwarn com.squareup.zstd.**


#############################################
# Android / Jetpack
#############################################

-keep class androidx.preference.** { *; }

# WorkManager database
-keep class androidx.work.impl.WorkDatabase_Impl { *; }


#############################################
# Gson / JSON / HTML Parsing
#############################################

-keep class com.google.gson.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }

-keep class org.jsoup.** { *; }
-keepclassmembers class org.jsoup.nodes.Document { *; }

# Upstream 3f366f69: platform org.json definitions (pairs with gradle exclude).
-dontwarn org.json.**
-keep class org.json.** { *; }


#############################################
# QuickJS / Native / Unsafe
#############################################

-keep,allowoptimization class app.cash.quickjs.** { public protected *; }

-keep class rx.internal.util.unsafe.** { *; }

# mpv-android-lib ships no consumer rules. libplayer.so looks up the
# private callbacks (MPV.event/eventProperty/logMessage) and MPVNode by
# JNI name, so R8 must not strip or rename anything in is.xyz.mpv.
-keep class is.xyz.mpv.** { *; }

-dontwarn sun.misc.Unsafe
-dontwarn org.graalvm.nativeimage.**
-dontwarn com.oracle.svm.core.annotate.**



# Keep RxJava unsafe internals
-keep class rx.internal.util.unsafe.** { *; }

# Keep fields (VERY IMPORTANT)
-keepclassmembers class rx.internal.util.unsafe.** {
    long producerIndex;
    long consumerIndex;
}

# Keep all rx internal operators (safe side)
-keep class rx.internal.** { *; }

# Extensions are separate APKs that call RxJava 1 (rx.Observable and its
# operators) from the host at runtime; R8 cannot see those calls.
-keep class rx.** { *; }
-keep interface rx.** { *; }

# Prevent stripping Unsafe usage
-dontwarn sun.misc.Unsafe

#############################################
# Charts (AAChart)
#############################################

-keep class com.github.aachartmodel.** { *; }
-dontwarn com.github.aachartmodel.**

#############################################
# libtorrent4j
#############################################
-keep class org.libtorrent4j.swig.libtorrent_jni { *; }

#############################################
# FFmpegKit (com.antonkarpenko)
#############################################
-keep class com.antonkarpenko.ffmpegkit.** { *; }
-dontwarn com.antonkarpenko.ffmpegkit.**

#############################################
# ML Kit Text Recognition (MAX MERGE M4C OCR)
#############################################
-keep class com.google.mlkit.vision.** { *; }
-dontwarn com.google.mlkit.vision.**
-keep class com.google.android.gms.internal.mlkit_vision_text** { *; }
-dontwarn com.google.android.gms.internal.mlkit_vision_text**
# CF-001: ML Kit common runtime is wired through Firebase component
# discovery (reflection), which R8 cannot trace: without these keeps the
# stripped ExecutorSelector/thread-pool runtime crashes MlKitInitProvider
# at startup on every minified build. Narrowly scoped to the common
# runtime + registrar; no new dontwarn (missing classes must stay loud).
-keep class com.google.mlkit.common.sdkinternal.** { *; }
-keep class com.google.mlkit.common.internal.CommonComponentRegistrar { *; }

#############################################
# Cloudstream plugin API & Rhino JS runtime
#############################################
# Cloudstream .cs3 plugins are loaded dynamically at runtime and link
# against the host's com.lagradost.** API classes and Rhino runtime.
-keep class com.lagradost.** { *; }
-dontwarn com.lagradost.**
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
# Rhino bundles a JSR-223 ScriptEngineFactory referencing desktop javax.script.*,
# which does not exist on Android.
-dontwarn javax.script.**
