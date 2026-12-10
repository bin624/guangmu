# R8 keep rules for the CI debug APK (see app/build.gradle.kts).
# Only keep what actually needs reflection; everything else stays shrinkable.

# --- TVBox 采集站爬虫 -------------------------------------------------------
# Spider jars are loaded by class name at runtime (DexClassLoader), so every
# interface they implement and every class they touch must survive R8.
-keep class com.github.catvod.** { *; }
-keep class com.github.tvbox.** { *; }
-keep class com.bin624.reeds.data.source.TvBoxSpiderRuntime { *; }
-keep class com.bin624.reeds.data.source.SubscriptionSourceRepository { *; }
-dontwarn com.github.catvod.**
-dontwarn com.github.tvbox.**

# --- 解析器 ----------------------------------------------------------------
# Resolvers are dispatched from string keys and instantiated reflectively.
-keep class com.bin624.reeds.parser.** { *; }

# --- 枚举 ----------------------------------------------------------------
# ProfileDestination.valueOf(...) looks enums up by name.
-keepclassmembers enum * { *; }
-keepnames enum * { *; }

# --- 第三方库的已知告警 ------------------------------------------------------
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn kotlinx.coroutines.debug.**
