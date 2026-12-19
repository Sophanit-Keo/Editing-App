# Project files are read and written with kotlinx.serialization. Its compiler plugin generates the
# serializers and the library ships its own R8 rules, so nothing extra is needed for it here.

# Names are kept, so crash reports from release builds read as they are, without a mapping file, and with line
# numbers that point at the right code. Shrinking and optimizing, which make the app fast, still happen.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Navigation saves the screens on the back stack by class name and finds them again with Class.forName.
-keep class * implements androidx.navigation3.runtime.NavKey
