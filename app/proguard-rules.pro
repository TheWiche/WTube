# Open source anyway; readable stack traces are worth more than a smaller APK.
-dontobfuscate

# NewPipeExtractor runs YouTube's player JavaScript with Rhino, which uses reflection.
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
# rhino-engine targets javax.script, which Android does not have.
-dontwarn javax.script.**
-dontwarn java.beans.**
-dontwarn jdk.dynalink.**
# Protobuf-lite messages are read reflectively.
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn com.google.re2j.**
-keepattributes *Annotation*,SourceFile,LineNumberTable
