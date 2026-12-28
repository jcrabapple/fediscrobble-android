-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn kotlinx.serialization.**
-keepclassmembers class app.fediscrobble.android.data.remote.** {
    *;
}
-keep,includedescriptorclasses class app.fediscrobble.android.data.remote.**$$serializer {
    *;
}
-keepclassmembers class app.fediscrobble.android.data.backup.** {
    *;
}
-keep,includedescriptorclasses class app.fediscrobble.android.data.backup.**$$serializer {
    *;
}
-keepclassmembers class app.fediscrobble.android.scrobble.** {
    *;
}
-keep,includedescriptorclasses class app.fediscrobble.android.scrobble.**$$serializer {
    *;
}
-keepclassmembers class app.fediscrobble.android.ui.collage.** {
    *;
}
-keepclassmembers class app.fediscrobble.android.ui.widget.** {
    *;
}
