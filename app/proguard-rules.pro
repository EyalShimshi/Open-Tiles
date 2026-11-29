# R8 shrinks and obfuscates release builds. Open Tiles reaches nothing by reflection (its JSON
# serializers are called directly). ONNX Runtime's native code looks up its Java classes, fields and
# methods by name, so they keep their names.
-keep class ai.onnxruntime.** { *; }

# Line numbers for crash reports. Class and method names are decoded with the build's
# mapping-N.zip from its release (MAINTAINING.md, "Crash reports").
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile