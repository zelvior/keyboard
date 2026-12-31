# Zelvi Keyboard R8 rules.
# The IME service and launcher activity are instantiated by Android from the
# manifest, so keep them explicitly.
-keep class com.zelvior.keyboard.ZelviImeService { <init>(...); }
-keep class com.zelvior.keyboard.MainActivity { <init>(...); }

# Enums reachable from the views above are kept by R8; be explicit anyway.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
