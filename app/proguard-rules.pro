-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn kotlinx.serialization.**
-keepclassmembers class app.fediscrobble.android.data.remote.** {
    *;
}
-keep,includedescriptorclasses class app.fediscrobble.android.data.remote.**$$serializer {
    *;
}
