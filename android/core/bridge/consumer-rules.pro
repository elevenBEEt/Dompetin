# JNA and the generated UniFFI bindings use reflection/native registration.
-keep class com.sun.jna.** { *; }
-keep class app.dompetin.bridge.nativeengine.** { *; }
-dontwarn java.awt.*
