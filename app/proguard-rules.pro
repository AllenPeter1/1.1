# Daily Tracker R8 rules.
# Room, Compose, DataStore and Navigation ship their own consumer rules, so nothing extra is required.
# Keep source file names and line numbers so Play Console crash reports stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Built-in voice (sherpa-onnx): native code looks up these classes and fields by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
