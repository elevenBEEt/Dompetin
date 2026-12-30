# Rules for JNA/UniFFI live in core/bridge/consumer-rules.pro.
# Keep names as written: crash reports stay readable, and nothing that goes by a name can change under the user's saved data.
-dontobfuscate
# ML Kit (receipt reading) creates its parts by name through their empty constructors. Without this the shrinker drops the
# constructors and every receipt fails with "Couldn't read it".
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
