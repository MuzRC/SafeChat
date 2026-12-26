# R8 Optimization Rules untuk SafeChat (MT6750 / Android 8.0+)
-keepattributes *Annotation*
-keepclassmembers class com.muzrc.safechat.model.** { *; }
-keepclassmembers class com.muzrc.safechat.updater.** { *; }
-keep class com.muzrc.safechat.updater.ApkDownloadService { *; }
-keep class androidx.core.content.FileProvider { *; }
-keep class androidx.appcompat.app.AppLocalesMetadataHolderService { *; }
-dontwarn java.nio.file.**
