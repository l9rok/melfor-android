# Melfor release rules
# Keep PdfBox-Android (reflection-heavy, reads bundled resources)
-keep class com.tom_roush.** { *; }
-dontwarn com.tom_roush.**
-keep class com.tom_roush.pdfbox.android.PDFBoxResourceLoader { *; }
-keep class org.apache.** { *; }
-dontwarn org.apache.**
# Compose / AndroidX consumer rules are bundled with the libraries.
