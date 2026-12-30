# 乐律课表 v1.0.0 R8 规则
# 目标：release 压缩不破坏 kotlinx.serialization、ML Kit OCR 与 Compose 反射入口。

-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-dontnote kotlinx.serialization.**

# kotlinx.serialization：保留生成的 serializer 与 Companion.serializer()
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lelv.timetable.**$$serializer { *; }
-keepclassmembers class com.lelv.timetable.** {
    *** Companion;
}
-keepclasseswithmembers class com.lelv.timetable.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 序列化 DTO 的字段名参与 JSON 契约，混淆字段名会让旧数据无法反序列化
-keepclassmembers class com.lelv.timetable.core.timetable.** {
    <fields>;
}
-keepclassmembers class com.lelv.timetable.data.** {
    <fields>;
}

# ML Kit bundled OCR 通过动态加载/反射注册组件，保留其入口
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text** { *; }
-dontwarn com.google.mlkit.**

# 桌面组件 Provider / 接收器由系统按类名实例化
-keep class com.lelv.timetable.widget.TimetableWidgetProvider { *; }
-keep class com.lelv.timetable.core.timetable.ClassReminderReceiver { *; }