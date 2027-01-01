# Release builds remove library code that the app never uses. See isMinifyEnabled in build.gradle.kts.

# Keep all of ControlMe's own code. Android, the widgets, and saved background jobs look some of it up by name.
-keep class app.controlme.** { *; }
-keep class com.scrolless.app.** { *; }

# Keep real names, so crash reports are easy to read.
-dontobfuscate
