# R8 shrinks and obfuscates release builds. Libraries bring their own keep rules; Open Tiles reaches
# nothing by reflection (its JSON serializers are called directly), so it needs none of its own.

# Line numbers for crash reports. Class and method names are decoded with the build's
# mapping-N.zip from its release (MAINTAINING.md, "Crash reports").
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile