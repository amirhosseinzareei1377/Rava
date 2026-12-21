# RAVA Android R8 / ProGuard rules
-keep class com.rava.core.protocol.proto.** { *; }
-keep class com.rava.core.audio.nativeengine.NativeAudioBridge { *; }
-keep class com.rava.core.telecom.RavaInCallService { *; }
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
-keepattributes Signature,InnerClasses,EnclosingMethod
