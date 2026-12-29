# Keep readable file names and line numbers for debugging.
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization (WatchSyncSnapshot / WatchCommand / WatchActionAck)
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
-keep @kotlinx.serialization.Serializable class id.aktiadi.semi.** { *; }

# Wear OS Data Layer listener service
-keep class id.aktiadi.semi.wear.WearSnapshotListenerService { *; }
-keep class * extends com.google.android.gms.wearable.WearableListenerService { *; }
-dontwarn com.google.android.gms.wearable.**
