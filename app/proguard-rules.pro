# Keep JNI entry points: they are reached from C++ by name.
-keep class com.osraworm.data.ai.** { *; }

# Vosk uses JNI as well.
-keep class org.vosk.** { *; }
-dontwarn org.vosk.**
