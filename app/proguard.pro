# Google's barcode library starts its parts by name. Its own rule keeps only the classes; since R8 "full mode" their constructors must be named as well,
# otherwise the scanner fails in the finished app with a NullPointerException.
-keepclassmembers class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
