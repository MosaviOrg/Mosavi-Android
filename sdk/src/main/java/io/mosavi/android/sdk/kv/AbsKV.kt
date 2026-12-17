package io.mosavi.android.sdk.kv

import com.tencent.mmkv.MMKV

abstract class AbsKV(private val kv: MMKV) : IKV {

    override fun sync() {
        kv.sync()
    }

    override fun clear() {
        kv.clearAll()
    }

    override fun contains(key: String): Boolean {
        return kv.contains(key)
    }

    override fun remove(key: String) {
        kv.remove(key)
    }

    override fun removeValue(key: String) {
        kv.removeValueForKey(key)
    }

    override fun putString(key: String, value: String) {
        kv.putString(key, value)
    }

    override fun getString(key: String, defValue: String): String {
        return kv.getString(key, defValue) ?: defValue
    }

    override fun putInt(key: String, value: Int) {
        kv.putInt(key, value)
    }

    override fun getInt(key: String, defValue: Int): Int {
        return kv.getInt(key, defValue)
    }

    override fun putLong(key: String, value: Long) {
        kv.putLong(key, value)
    }

    override fun getLong(key: String, defValue: Long): Long {
        return kv.getLong(key, defValue)
    }

    override fun putFloat(key: String, value: Float) {
        kv.putFloat(key, value)
    }

    override fun getFloat(key: String, defValue: Float): Float {
        return kv.getFloat(key, defValue)
    }

    override fun putBoolean(key: String, value: Boolean) {
        kv.putBoolean(key, value)
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean {
        return kv.getBoolean(key, defValue)
    }

    override fun putStringSet(key: String, value: MutableSet<String>) {
        kv.putStringSet(key, value)
    }

    override fun getStringSet(key: String, defValue: MutableSet<String>?): MutableSet<String>? {
        return kv.getStringSet(key, defValue)
    }

    override fun putBytes(key: String, value: ByteArray?) {
        kv.putBytes(key, value)
    }

    override fun getBytes(key: String, defValue: ByteArray?): ByteArray? {
        return kv.getBytes(key, defValue)
    }

    override fun putBytesWithExpireTime(key: String, value: ByteArray?, expireTime: Int) {
        kv.putBytes(key, value, expireTime)
    }
}