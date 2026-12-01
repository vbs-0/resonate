# Android instantiates these components by the class names in the manifest.
-keep,allowoptimization class com.resonate.speakercleaner.MainActivity {
    public <init>();
}
-keep,allowoptimization class com.resonate.speakercleaner.CleanerTileService {
    public <init>();
}

# The Rust audio bridge uses these exact class and method names in its JNI exports.
-keep,allowoptimization class com.resonate.speakercleaner.ToneEngine {
    native <methods>;
}

-keepattributes SourceFile,LineNumberTable
