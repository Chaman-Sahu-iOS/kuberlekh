# Release builds shrink and obfuscate the code (R8). Keep what is reached from native code or by name.

# SQLCipher: its native library calls back into these Java classes by name. Without this the
# encrypted database fails to open on launch.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.**

# androidx.sqlite / SQLDelight driver: interfaces used through the framework.
-keep class androidx.sqlite.** { *; }

# Coroutines / kotlinx: no reflection used by the app; silence optional-dependency warnings.
-dontwarn kotlinx.coroutines.**
-dontwarn org.slf4j.**

# Keep line numbers for readable crash stack traces from testers (file names stay obfuscated).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
