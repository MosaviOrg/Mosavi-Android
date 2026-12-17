# GSYVideoPlayer / ijkplayer: neither ships consumer rules.
# gsy's PlayerFactory / CacheFactory instantiate managers reflectively via Class.newInstance(),
# so the video / cache packages must be kept entirely. utils and ijk are kept as-is for now; narrow them after the playback path is regression-tested.
-keep class com.shuyu.gsyvideoplayer.video.** { *; }
-keep class com.shuyu.gsyvideoplayer.cache.** { *; }
-keep class com.shuyu.gsyvideoplayer.utils.** { *; }
-dontwarn com.shuyu.gsyvideoplayer.video.**
-dontwarn com.shuyu.gsyvideoplayer.utils.**
-keep class tv.danmaku.ijk.** { *; }
-dontwarn tv.danmaku.ijk.**
