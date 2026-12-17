package io.mosavi.android.sdk.net.http.convert;

import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.JsonDataException;
import com.squareup.moshi.JsonReader;

import org.json.JSONObject;

import java.io.IOException;

import okhttp3.ResponseBody;
import okio.BufferedSource;
import okio.ByteString;
import retrofit2.Converter;

final class MoshiResponseBodyConverter<T> implements Converter<ResponseBody, T> {
    private static final ByteString UTF8_BOM = ByteString.decodeHex("EFBBBF");

    private final JsonAdapter<T> adapter;

    MoshiResponseBodyConverter(JsonAdapter<T> adapter) {
        this.adapter = adapter;
    }

    @Override
    public T convert(ResponseBody value) throws IOException {
        String body = value.string();
        String newBody = body;
        try {
            JSONObject obj = new JSONObject(body);
            int code = obj.getInt("code");
            if (code != 0) {
                obj.put("data", JSONObject.NULL);
            }
            newBody = obj.toString();
        } catch (Exception e) {
        }
        ResponseBody response = ResponseBody.create(value.contentType(), newBody);
        BufferedSource source = response.source();
        try {
            // Moshi has no document-level API so the responsibility of BOM skipping falls to whatever
            // is delegating to it. Since it's a UTF-8-only library as well we only honor the UTF-8 BOM.
            if (source.rangeEquals(0, UTF8_BOM)) {
                source.skip(UTF8_BOM.size());
            }
            JsonReader reader = JsonReader.of(source);
            T result;
            try {
                result = adapter.fromJson(reader);
            } catch (JsonDataException e) {
                return null;
            }
            if (reader.peek() != JsonReader.Token.END_DOCUMENT) {
                throw new JsonDataException("JSON document was not fully consumed.");
            }
            return result;
        } finally {
            value.close();
            response.close();
        }
    }
}