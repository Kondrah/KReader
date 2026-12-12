# pdfbox-android: optional JPEG2000 / JBIG2 codecs and desktop-only classes are not bundled.
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.xml.**
-dontwarn java.awt.**
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }

# jsoup optional dependency
-dontwarn org.jspecify.annotations.**
-dontwarn com.google.re2j.**
