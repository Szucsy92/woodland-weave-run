# R8 rules for the release build. The game's own code needs none (no reflection, no JNI, no serialization library); org.json is the platform's.
# If a release build ever misbehaves where debug does not, the first suspect is shrinking: add a -keep here.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# The Racer's multiplayer: WebRTC's native library looks its Java classes up by name (JNI), which R8 cannot see. All of it stays as it is.
-keep class org.webrtc.** { *; }
-keep class org.jni_zero.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn org.webrtc.**
-dontwarn org.jni_zero.**
# OkHttp's optional TLS providers, not on Android.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
