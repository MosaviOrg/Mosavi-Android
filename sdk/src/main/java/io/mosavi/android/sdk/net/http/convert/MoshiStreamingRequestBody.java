package io.mosavi.android.sdk.net.http.convert;


import static io.mosavi.android.sdk.net.http.convert.MoshiRequestBodyConverter.MEDIA_TYPE;

import com.squareup.moshi.JsonAdapter;

import java.io.IOException;

import okhttp3.MediaType;
import okhttp3.RequestBody;
import okio.BufferedSink;

final class MoshiStreamingRequestBody<T> extends RequestBody {
    private final JsonAdapter<T> adapter;
    private final T value;

    public MoshiStreamingRequestBody(JsonAdapter<T> adapter, T value) {
        this.adapter = adapter;
        this.value = value;
    }

    @Override
    public MediaType contentType() {
        return MEDIA_TYPE;
    }

    @Override
    public void writeTo(BufferedSink sink) throws IOException {
        adapter.toJson(sink, value);
    }
}