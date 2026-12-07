# Project files are read and written with kotlinx.serialization. Its compiler plugin generates the
# serializers and the library ships its own R8 rules, so nothing extra is needed for it here.

# Keep line numbers so crash reports from release builds point at the right code.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
