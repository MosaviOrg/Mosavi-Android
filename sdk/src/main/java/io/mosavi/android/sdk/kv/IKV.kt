package io.mosavi.android.sdk.kv

internal interface IKV {

    fun sync()
    fun clear()
    fun contains(key: String): Boolean
    fun remove(key: String)
    fun removeValue(key: String)
    fun putString(key: String, value: String)
    fun getString(key: String, defValue: String): String
    fun putInt(key: String, value: Int)
    fun getInt(key: String, defValue: Int): Int
    fun putLong(key: String, value: Long)
    fun getLong(key: String, defValue: Long): Long
    fun putFloat(key: String, value: Float)
    fun getFloat(key: String, defValue: Float): Float
    fun putBoolean(key: String, value: Boolean)
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun putStringSet(key: String, value: MutableSet<String>)
    fun getStringSet(key: String, defValue: MutableSet<String>?): MutableSet<String>?
    fun putBytes(key: String, value: ByteArray?)
    fun getBytes(key: String, defValue: ByteArray?): ByteArray?
    fun putBytesWithExpireTime(key: String, value: ByteArray?,expireTime:Int)
}