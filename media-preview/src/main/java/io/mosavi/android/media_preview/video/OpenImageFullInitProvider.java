package io.mosavi.android.media_preview.video;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

import com.flyjingfish.openimagecoillib.CoilDownloadMediaHelper;
import com.flyjingfish.openimagelib.OpenImageConfig;
import com.flyjingfish.openimagelib.listener.DownloadMediaHelper;
import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;

import tv.danmaku.ijk.media.exo2.ExoPlayerCacheManager;
import tv.danmaku.ijk.media.exo2.ExoSourceManager;


public class OpenImageFullInitProvider extends ContentProvider {
    @Override
    @OptIn(markerClass = UnstableApi.class)
    public boolean onCreate() {
        FullGlideDownloadMediaHelper fullGlideDownloadMediaHelper = FullGlideDownloadMediaHelper.getInstance();
        // Initialize the class for downloading original images or videos
        if (OpenImageConfig.getInstance().getDownloadMediaHelper() == null || OpenImageConfig.getInstance().getDownloadMediaHelper() != fullGlideDownloadMediaHelper) {
            try {
                fullGlideDownloadMediaHelper.setDefaultDownloadMediaHelper(new CoilDownloadMediaHelper());
            } catch (NoClassDefFoundError e) {
                DownloadMediaHelper oldDownloadMediaHelper = OpenImageConfig.getInstance().getDownloadMediaHelper();
                if (oldDownloadMediaHelper != null) {
                    fullGlideDownloadMediaHelper.setDefaultDownloadMediaHelper(oldDownloadMediaHelper);
                }
            }
            OpenImageConfig.getInstance().setDownloadMediaHelper(fullGlideDownloadMediaHelper);
        }
        OpenImageConfig.getInstance().setPreloadCount(false, 2);
        // Use a custom PlayerManager that lowers ExoPlayer's bufferForPlaybackMs from the default 2.5s to 800ms,
        // speeding up the first frame of encrypted videos (see MossExo2PlayerManager's KDoc).
        PlayerFactory.setPlayManager(MossExo2PlayerManager.class);
        CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
        if (getContext() != null) {
            tv.danmaku.ijk.media.exo2.ExoMediaSourceInterceptListener current =
                ExoSourceManager.getExoMediaSourceInterceptListener();
            if (!(current instanceof EncryptedPreviewMediaSourceInterceptor)) {
                ExoSourceManager.setExoMediaSourceInterceptListener(
                    new EncryptedPreviewMediaSourceInterceptor(getContext(), current)
                );
            }
        }
        return true;
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection, @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        return null;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

}
