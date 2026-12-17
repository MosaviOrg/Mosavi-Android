# open-image-coil is compiled against OkHttp 4 and references okhttp3.internal.Util, which was removed in 5.x.
# The symbol is only referenced in one internal logging branch that is never reached at runtime, so only the warning is suppressed.
-dontwarn okhttp3.internal.Util
