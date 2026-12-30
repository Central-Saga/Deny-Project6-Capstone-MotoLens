# Keep Retrofit & Gson Models
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep class com.motolens.app.data.model.** { *; }

# Strip verbose/debug/info/warn Android Log calls in release R8 builds (AND-13.04)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# Keep ONNX Runtime Android JNI classes and native callbacks (DEV-06.03)
-keep class ai.onnxruntime.** { *; }
