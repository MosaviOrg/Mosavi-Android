package io.mosavi.android.sdk.util

import androidx.annotation.Keep
import com.squareup.moshi.FromJson
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.Types
import com.squareup.moshi.adapters.Rfc3339DateJsonAdapter
import com.squareup.moshi.internal.Util
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okio.Buffer
import okio.BufferedSource
import java.io.InputStream
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.util.Date
import kotlin.reflect.full.memberProperties

@Keep
object MoshiUtil {

    val moshiBuild: Moshi =
        Moshi.Builder().add(Date::class.java, Rfc3339DateJsonAdapter().nullSafe())
            .add(KotlinTupleJsonAdapterFactory())
            .add(KotlinJsonAdapterFactory()).build()

    //Plain serialization
    @Keep
    fun <T> fromJson(json: String, type: Type): T? = getAdapter<T>(type).fromJson(json)

    @Keep
    fun <T> fromJson(buffer: BufferedSource, type: Type): T? = getAdapter<T>(type).fromJson(buffer)

    @Keep
    fun <T> fromJson(`is`: InputStream, type: Type): T? =
        getAdapter<T>(type).fromJson(Buffer().readFrom(`is`))

    @Keep
    fun <T> fromJson(reader: JsonReader, type: Type): T? = getAdapter<T>(type).fromJson(reader)

    //Serialization with automatic type resolution; slower
    @Keep
    inline fun <reified T : Any> fromJson(json: String): T? = getAdapter<T>().fromJson(json)

    @Keep
    inline fun <reified T> fromJson(buffer: BufferedSource): T? = getAdapter<T>().fromJson(buffer)

    @Keep
    inline fun <reified T> fromJson(`is`: InputStream): T? =
        getAdapter<T>().fromJson(Buffer().readFrom(`is`))

    @Keep
    inline fun <reified T> fromJson(reader: JsonReader): T? = getAdapter<T>().fromJson(reader)

    @Keep
    //Efficient deserialization into a list
    inline fun <reified T> listFromJson(json: String): MutableList<T> =
        fromJson(json, Types.newParameterizedType(MutableList::class.java, T::class.java))
            ?: mutableListOf()

    @Keep
    inline fun <reified T> listFromJson(buffer: BufferedSource): MutableList<T> =
        fromJson(buffer, Types.newParameterizedType(MutableList::class.java, T::class.java))
            ?: mutableListOf()

    @Keep
    inline fun <reified T> listFromJson(`is`: InputStream): MutableList<T> =
        fromJson(`is`, Types.newParameterizedType(MutableList::class.java, T::class.java))
            ?: mutableListOf()

    @Keep
    inline fun <reified T> listFromJson(reader: JsonReader): MutableList<T> =
        fromJson(reader, Types.newParameterizedType(MutableList::class.java, T::class.java))
            ?: mutableListOf()

    //Efficient deserialization into a map
    @Keep
    inline fun <reified K, reified V> mapFromJson(json: String): MutableMap<K, V> = fromJson(
        json, Types.newParameterizedType(MutableMap::class.java, K::class.java, V::class.java)
    ) ?: mutableMapOf()

    @Keep
    inline fun <reified K, reified V> mapFromJson(buffer: BufferedSource): MutableMap<K, V> =
        fromJson(
            buffer, Types.newParameterizedType(MutableMap::class.java, K::class.java, V::class.java)
        ) ?: mutableMapOf()

    @Keep
    inline fun <reified K, reified V> mapFromJson(`is`: InputStream): MutableMap<K, V> = fromJson(
        `is`, Types.newParameterizedType(MutableMap::class.java, K::class.java, V::class.java)
    ) ?: mutableMapOf()

    @Keep
    inline fun <reified K, reified V> mapFromJson(reader: JsonReader): MutableMap<K, V> = fromJson(
        reader, Types.newParameterizedType(MutableMap::class.java, K::class.java, V::class.java)
    ) ?: mutableMapOf()

    //Deserialization
    @Keep
    inline fun <reified T> toJson(t: T) = getAdapter<T>().toJson(t) ?: ""

    @Keep
    fun <T> getAdapter(type: Type): JsonAdapter<T> = moshiBuild.adapter(type)

    @Keep
    inline fun <reified T> getAdapter(): JsonAdapter<T> =
        moshiBuild.adapter(object : TypeToken<T>() {}.type)

}

/**
 * Generic adapter supporting Triple and Pair
 */
class KotlinTupleJsonAdapterFactory : JsonAdapter.Factory {
    override fun create(
        type: Type,
        annotations: MutableSet<out Annotation>,
        moshi: Moshi
    ): JsonAdapter<*>? {
        val rawType = Types.getRawType(type)

        return when (rawType) {
            Triple::class.java -> {
                val paramTypes = (type as ParameterizedType).actualTypeArguments
                TripleAdapter(
                    moshi.adapter<Any?>(paramTypes[0]),
                    moshi.adapter<Any?>(paramTypes[1]),
                    moshi.adapter<Any?>(paramTypes[2])
                )
            }

            Pair::class.java -> {
                val paramTypes = (type as ParameterizedType).actualTypeArguments
                PairAdapter(
                    moshi.adapter<Any?>(paramTypes[0]),
                    moshi.adapter<Any?>(paramTypes[1])
                )
            }

            else -> null
        }
    }

    class TripleAdapter<A, B, C>(
        private val aAdapter: JsonAdapter<A?>,
        private val bAdapter: JsonAdapter<B?>,
        private val cAdapter: JsonAdapter<C?>
    ) : JsonAdapter<Triple<A?, B?, C?>>() {

        @FromJson
        override fun fromJson(reader: JsonReader): Triple<A?, B?, C?>? {
            var first: A? = null
            var second: B? = null
            var third: C? = null

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "first" -> first = aAdapter.fromJson(reader)
                    "second" -> second = bAdapter.fromJson(reader)
                    "third" -> third = cAdapter.fromJson(reader)
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            return Triple(first, second, third)
        }

        @ToJson
        override fun toJson(writer: JsonWriter, value: Triple<A?, B?, C?>?) {
            if (value == null) {
                writer.nullValue()
                return
            }
            writer.beginObject()
            writer.name("first"); aAdapter.toJson(writer, value.first)
            writer.name("second"); bAdapter.toJson(writer, value.second)
            writer.name("third"); cAdapter.toJson(writer, value.third)
            writer.endObject()
        }
    }

    class PairAdapter<A, B>(
        private val aAdapter: JsonAdapter<A?>,
        private val bAdapter: JsonAdapter<B?>
    ) : JsonAdapter<Pair<A?, B?>>() {

        @FromJson
        override fun fromJson(reader: JsonReader): Pair<A?, B?>? {
            var first: A? = null
            var second: B? = null

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "first" -> first = aAdapter.fromJson(reader)
                    "second" -> second = bAdapter.fromJson(reader)
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            return Pair(first, second)
        }

        @ToJson
        override fun toJson(writer: JsonWriter, value: Pair<A?, B?>?) {
            if (value == null) {
                writer.nullValue()
                return
            }
            writer.beginObject()
            writer.name("first"); aAdapter.toJson(writer, value.first)
            writer.name("second"); bAdapter.toJson(writer, value.second)
            writer.endObject()
        }
    }
}

@Keep
abstract class TypeToken<T> {
    val type: Type
        get() = run {
            val superclass = javaClass.genericSuperclass
            if (superclass is ParameterizedType) {
                Util.canonicalize((superclass).actualTypeArguments[0])
            } else {
                throw IllegalArgumentException("missing type parameter.")
            }
        }
}


@Keep
inline fun <reified T : Any> String.fromJson(): T? {
    try {
        return MoshiUtil.fromJson<T>(this)
    } catch (e: Exception) {
        L.e(e)
        return null
    }
}

@Keep
fun Any.toJson(): String {
    try {
        return MoshiUtil.toJson(this)
    } catch (e: Exception) {
        e.printStackTrace()
        L.e(e)
        return ""
    }
}

@Keep
fun Any.toQueryMap(ignoreNull: Boolean = true): Map<String, String?> {
    val map = mutableMapOf<String, String?>()
    this::class.memberProperties.forEach { prop ->
        val value = prop.getter.call(this)
        if (value != null) {
            map[prop.name] = value.toString()
        } else if (!ignoreNull) {
            map[prop.name] = null
        }
    }
    return map
}