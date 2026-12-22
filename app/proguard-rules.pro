# O motor yt-dlp/FFmpeg e o codigo do app ficam intactos no R8.
# A reducao vem das dependencias e dos recursos nao usados.
-keep class com.cysarnujon.baixar.** { *; }
-keep class com.yausername.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.fasterxml.jackson.**
-dontwarn okhttp3.**
-dontwarn okio.**
