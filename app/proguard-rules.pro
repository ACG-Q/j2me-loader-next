# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in C:\tools\adt-bundle-windows-x86_64-20131030\sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}
-keep class javax.** { *; }
-keep class com.kddi.** { *; }
-keep class com.siemens.mp.** { *; }
-keep class com.samsung.util.** { *; }
-keep class com.sonyericsson.accelerometer.** { *; }
-keep class com.sprintpcs.media.** { *; }
-keep class com.mascotcapsule.micro3d.v3.** { *; }
-keep class com.mexa.** { *; }
-keep class com.mot.** { *; }
-keep class com.j_phone.** { *; }
-keep class com.jblend.** { *; }
-keep class com.motorola.** { *; }
-keep class com.nokia.mid.** { *; }
-keep class com.sun.midp.midlet.** { *; }
-keep class com.vodafone.** { *; }
-keep class mmpp.media.** { *; }
-keep class org.microemu.** { *; }
-keep class ru.playsoftware.j2meloader.util.SparseIntArrayAdapter { *; }
# Keep the BuildConfig
-keep class ru.playsoftware.j2meloader.BuildConfig { *; }

-keep class androidx.appcompat.widget.SearchView { *; }
-keep class com.arthenica.mobileffmpeg.** { *; }
-keep class org.acra.attachment.DefaultAttachmentProvider { *; }

# Rhino 通过反射加载 VMBridge 实现，R8 不能裁剪
-keep class org.mozilla.javascript.VMBridge { *; }
-keep class org.mozilla.javascript.jdk18.** { *; }
-keep class ru.playsoftware.j2meloader.crashes.models.* { *; }

# Rhino：JS 引擎大量靠反射与「按名字加载」工作。R8 会把 VMBridge 改名成 kc3 之类，
# 运行时 VMBridge.loadVM() 按原类名查找就会失败，表现为「源脚本不可用：kc3」。
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.javascript.tools.** { *; }
-dontwarn org.mozilla.javascript.**
-keepattributes Signature,Exceptions,InnerClasses,EnclosingMethod,*Annotation*

# 在线游戏源：脚本回调、反射与 Gson 泛型都要保持名字
-keep class ru.playsoftware.j2meloader.online.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
