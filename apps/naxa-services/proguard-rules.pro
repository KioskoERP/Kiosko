# Keep Room schema metadata and Supabase model names used by reflection/serialization.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keepclassmembers class * { @androidx.room.* <fields>; }
-dontwarn kotlinx.serialization.**
