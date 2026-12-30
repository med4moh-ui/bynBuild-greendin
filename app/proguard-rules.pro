# قواعد R8 للنسخة المحسّنة (release)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.debtledger.app.data.local.** { *; }
-keep interface com.debtledger.app.work.WorkerEntryPoint { *; }
-keep class * extends androidx.work.ListenableWorker { public <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class com.debtledger.app.widget.TotalsWidgetProvider
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn org.xmlpull.**
-dontwarn javax.annotation.**
