# Keep kotlinx.serialization runtime helpers (used only for JsonElement parsing here).
-keepattributes *Annotation*
-keep class kotlinx.serialization.json.** { *; }
