-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.sillyandroid.tavern.**$$serializer { *; }
-keepclassmembers class com.sillyandroid.tavern.** { *** Companion; }
-keepclasseswithmembers class com.sillyandroid.tavern.** { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep JNI native bridge & progress callback for local stable-diffusion.cpp engine
-keep class com.sillyandroid.tavern.imagegen.LocalImageNative { *; }
-keep interface com.sillyandroid.tavern.imagegen.NativeProgressCallback { *; }
-keep class * implements com.sillyandroid.tavern.imagegen.NativeProgressCallback { *; }
