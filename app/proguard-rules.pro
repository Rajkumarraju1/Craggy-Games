# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserve line numbers and anonymized source file info for Play Console stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve @JavascriptInterface methods for WebView JS bridges.
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve @Keep annotations and annotated members.
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# Preserve catalog models, enum values/valueOf (used by games.json & GameMonetize parsing).
-keep class com.rkdevstudios.craggygames.data.Game { *; }
-keep class com.rkdevstudios.craggygames.data.Orientation { *; }
-keep class com.rkdevstudios.craggygames.data.CatalogRemoteSource$** { *; }
-keep class com.rkdevstudios.craggygames.data.GameMonetizeRemoteSource$** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Google Mobile Ads (AdMob) & User Messaging Platform (UMP).
-keep class com.google.android.gms.ads.** { *; }
-keep public class com.google.android.gms.ads.AdActivity
-keep public class com.google.android.gms.ads.MobileAdsInitProvider
-dontwarn com.google.android.gms.ads.**
-keep class com.google.android.ump.** { *; }
-dontwarn com.google.android.ump.**