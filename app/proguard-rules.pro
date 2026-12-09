# Keep JNI native bridge entry points
-keepclassmembers class com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor {
    native <methods>;
}
-keep class com.alpha10.webserver.infrastructure.nativebridge.NativeExecResult { *; }
