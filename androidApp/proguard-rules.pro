# Keep readable file names and line numbers for Firebase Crashlytics stack traces.
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization (Navigation Compose @Serializable routes + Firestore DTOs)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class id.aktiadi.semi.**$$serializer { *; }
-keepclassmembers class id.aktiadi.semi.** {
    *** Companion;
}
-keepclasseswithmembers class id.aktiadi.semi.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve Compose Navigation @Serializable route classes & companions
-keep @kotlinx.serialization.Serializable class id.aktiadi.semi.** { *; }

# Koin DI
-keep class org.koin.** { *; }
-dontwarn org.koin.**

# GitLive Firebase KMP & Firebase SDK
-keep class dev.gitlive.firebase.** { *; }
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-dontwarn dev.gitlive.firebase.**

# AndroidX Credentials & Google Sign-In
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**

# Jetpack Glance Quick-Subtract Widget
-keep class id.aktiadi.semi.widget.** { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { *; }
-dontwarn androidx.glance.**

# WorkManager / Room (transitively pulled in by Jetpack Glance 1.2.0):
# room-runtime:2.2.5 and work-runtime:2.7.1 predate R8 full mode and omit
# explicit <init>() keeps on reflective RoomDatabase_Impl and InputMerger subclasses.
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class * extends androidx.work.InputMerger {
    <init>();
}

# Wear OS Data Layer phone relay
-keep class id.aktiadi.semi.watch.SemiWearableListenerService { *; }
-keep class * extends com.google.android.gms.wearable.WearableListenerService { *; }
-dontwarn com.google.android.gms.wearable.**
