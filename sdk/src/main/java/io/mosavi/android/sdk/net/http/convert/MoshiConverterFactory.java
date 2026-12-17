package io.mosavi.android.sdk.net.http.convert;


import static java.util.Collections.unmodifiableSet;

import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.JsonQualifier;
import com.squareup.moshi.Moshi;

import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Converter;
import retrofit2.Retrofit;

public class MoshiConverterFactory extends Converter.Factory {
    private final Moshi moshi;
    private final boolean lenient;
    private final boolean failOnUnknown;
    private final boolean serializeNulls;
    private final boolean streaming;
    private MoshiConverterFactory(
            Moshi moshi,
            boolean lenient,
            boolean failOnUnknown,
            boolean serializeNulls,
            boolean streaming) {
        this.moshi = moshi;
        this.lenient = lenient;
        this.failOnUnknown = failOnUnknown;
        this.serializeNulls = serializeNulls;
        this.streaming = streaming;
    }

    /**
     * Create an instance using a default {@link Moshi} instance for conversion.
     */
    public static MoshiConverterFactory create() {
        return create(new Moshi.Builder().build());
    }

    /**
     * Create an instance using {@code moshi} for conversion.
     */
    @SuppressWarnings("ConstantConditions") // Guarding public API nullability.
    public static MoshiConverterFactory create(Moshi moshi) {
        if (moshi == null) throw new NullPointerException("moshi == null");
        return new MoshiConverterFactory(moshi, false, false, false, false);
    }

    private static Set<? extends Annotation> jsonAnnotations(Annotation[] annotations) {
        Set<Annotation> result = null;
        for (Annotation annotation : annotations) {
            if (annotation.annotationType().isAnnotationPresent(JsonQualifier.class)) {
                if (result == null) result = new LinkedHashSet<>();
                result.add(annotation);
            }
        }
        return result != null ? unmodifiableSet(result) : Collections.emptySet();
    }

    /**
     * Return a new factory which uses {@linkplain JsonAdapter#lenient() lenient} adapters.
     */
    public MoshiConverterFactory asLenient() {
        return new MoshiConverterFactory(moshi, true, failOnUnknown, serializeNulls, streaming);
    }

    /**
     * Return a new factory which uses {@link JsonAdapter#failOnUnknown()} adapters.
     */
    public MoshiConverterFactory failOnUnknown() {
        return new MoshiConverterFactory(moshi, lenient, true, serializeNulls, streaming);
    }

    /**
     * Return a new factory which includes null values into the serialized JSON.
     */
    public MoshiConverterFactory withNullSerialization() {
        return new MoshiConverterFactory(moshi, lenient, failOnUnknown, true, streaming);
    }

    /**
     * Return a new factory which streams serialization of request messages to bytes on the HTTP thread
     * This is either the calling thread for {@link Call#execute()}, or one of OkHttp's background
     * threads for {@link Call#enqueue}. Response bytes are always converted to message instances on
     * one of OkHttp's background threads.
     */
    public MoshiConverterFactory withStreaming() {
        return new MoshiConverterFactory(moshi, lenient, failOnUnknown, serializeNulls, true);
    }

    @Override
    public Converter<ResponseBody, ?> responseBodyConverter(
            Type type, Annotation[] annotations, Retrofit retrofit) {
        JsonAdapter<?> adapter = moshi.adapter(type, jsonAnnotations(annotations));
        if (lenient) {
            adapter = adapter.lenient();
        }
        if (failOnUnknown) {
            adapter = adapter.failOnUnknown();
        }
        if (serializeNulls) {
            adapter = adapter.serializeNulls();
        }
        return new MoshiResponseBodyConverter<>(adapter);
    }

    @Override
    public Converter<?, RequestBody> requestBodyConverter(
            Type type,
            Annotation[] parameterAnnotations,
            Annotation[] methodAnnotations,
            Retrofit retrofit) {
        JsonAdapter<?> adapter = moshi.adapter(type, jsonAnnotations(parameterAnnotations));
        if (lenient) {
            adapter = adapter.lenient();
        }
        if (failOnUnknown) {
            adapter = adapter.failOnUnknown();
        }
        if (serializeNulls) {
            adapter = adapter.serializeNulls();
        }
        return new MoshiRequestBodyConverter<>(adapter, streaming);
    }
}