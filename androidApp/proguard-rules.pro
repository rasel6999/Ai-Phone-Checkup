# PowerProfile is read by reflection for the design battery capacity.
-dontwarn com.android.internal.os.PowerProfile
-keep class com.macwap.phonecheck.** { *; }

# LibADB reads Conscrypt by reflection for Wireless debugging pairing.
-keep class org.conscrypt.** { *; }
-keep class io.github.muntashirakon.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn io.github.muntashirakon.**
-dontwarn javax.naming.**
